#!/usr/bin/env python3
# ChatYUE TCP 服务的数据层：账号、会话、消息
import hashlib
import os
import sqlite3
import threading
import time
import uuid

PBKDF2_ROUNDS = 120000


def make_password(password, salt=None):
    salt = salt or os.urandom(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, PBKDF2_ROUNDS)
    return "pbkdf2_sha256$%d$%s$%s" % (PBKDF2_ROUNDS, salt.hex(), digest.hex())


def check_password(password, stored):
    try:
        algo, rounds, salt_hex, hash_hex = stored.split("$")
        if algo != "pbkdf2_sha256":
            return False
        digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"),
                                     bytes.fromhex(salt_hex), int(rounds))
        return digest.hex() == hash_hex
    except Exception:
        return False


class DB(object):
    def __init__(self, path):
        folder = os.path.dirname(path)
        if folder and not os.path.isdir(folder):
            os.makedirs(folder)
        self.path = path
        self.conn = sqlite3.connect(path, check_same_thread=False, timeout=15)
        self.conn.row_factory = sqlite3.Row
        self.lock = threading.RLock()
        self._init()

    def _init(self):
        with self.lock:
            self.conn.executescript(
                """
                PRAGMA journal_mode=WAL;
                PRAGMA synchronous=NORMAL;
                CREATE TABLE IF NOT EXISTS users(
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    username TEXT UNIQUE NOT NULL,
                    nickname TEXT,
                    pwd_hash TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    last_login INTEGER
                );
                CREATE TABLE IF NOT EXISTS sessions(
                    token TEXT PRIMARY KEY,
                    user_id INTEGER NOT NULL,
                    created_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL,
                    last_seen INTEGER
                );
                CREATE TABLE IF NOT EXISTS conversations(
                    id TEXT PRIMARY KEY,
                    user_id INTEGER NOT NULL,
                    title TEXT,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                );
                CREATE TABLE IF NOT EXISTS messages(
                    id TEXT PRIMARY KEY,
                    conversation_id TEXT NOT NULL,
                    user_id INTEGER NOT NULL,
                    role TEXT NOT NULL,
                    content TEXT,
                    reasoning TEXT,
                    meta TEXT,
                    created_at INTEGER NOT NULL
                );
                CREATE INDEX IF NOT EXISTS idx_msg_conv ON messages(conversation_id, created_at);
                CREATE INDEX IF NOT EXISTS idx_conv_user ON conversations(user_id, updated_at);
                """
            )
            self.conn.commit()

    # ------------------------------------------------------------ 账号
    def create_user(self, username, password, nickname=None):
        now = int(time.time())
        with self.lock:
            if self.conn.execute("SELECT 1 FROM users WHERE username=?", (username,)).fetchone():
                raise ValueError("用户名已存在")
            cur = self.conn.execute(
                "INSERT INTO users(username, nickname, pwd_hash, created_at, last_login) VALUES(?,?,?,?,?)",
                (username, nickname or username, make_password(password), now, now),
            )
            self.conn.commit()
            return {"id": cur.lastrowid, "username": username,
                    "nickname": nickname or username, "created_at": now}

    def verify_user(self, username, password):
        with self.lock:
            row = self.conn.execute("SELECT * FROM users WHERE username=?", (username,)).fetchone()
            if not row or not check_password(password, row["pwd_hash"]):
                return None
            self.conn.execute("UPDATE users SET last_login=? WHERE id=?", (int(time.time()), row["id"]))
            self.conn.commit()
            return {"id": row["id"], "username": row["username"],
                    "nickname": row["nickname"], "created_at": row["created_at"]}

    def get_user(self, user_id):
        with self.lock:
            row = self.conn.execute("SELECT * FROM users WHERE id=?", (user_id,)).fetchone()
            if not row:
                return None
            return {"id": row["id"], "username": row["username"],
                    "nickname": row["nickname"], "created_at": row["created_at"]}

    # ------------------------------------------------------------ 会话令牌
    def create_session(self, user_id, days):
        token = uuid.uuid4().hex + uuid.uuid4().hex[:16]
        now = int(time.time())
        with self.lock:
            self.conn.execute(
                "INSERT INTO sessions(token, user_id, created_at, expires_at, last_seen) VALUES(?,?,?,?,?)",
                (token, user_id, now, now + days * 86400, now),
            )
            self.conn.commit()
        return token

    def get_session(self, token):
        if not token:
            return None
        now = int(time.time())
        with self.lock:
            row = self.conn.execute(
                "SELECT * FROM sessions WHERE token=? AND expires_at>?", (token, now)
            ).fetchone()
            if not row:
                return None
            self.conn.execute("UPDATE sessions SET last_seen=? WHERE token=?", (now, token))
            self.conn.commit()
            return row["user_id"]

    def delete_session(self, token):
        with self.lock:
            self.conn.execute("DELETE FROM sessions WHERE token=?", (token,))
            self.conn.commit()

    # ------------------------------------------------------------ 会话/消息
    def list_conversations(self, user_id):
        with self.lock:
            rows = self.conn.execute(
                "SELECT * FROM conversations WHERE user_id=? ORDER BY updated_at DESC", (user_id,)
            ).fetchall()
            return [{"id": r["id"], "title": r["title"],
                     "created_at": r["created_at"], "updated_at": r["updated_at"]} for r in rows]

    def create_conversation(self, user_id, title):
        conv_id = uuid.uuid4().hex
        now = int(time.time())
        with self.lock:
            self.conn.execute(
                "INSERT INTO conversations(id, user_id, title, created_at, updated_at) VALUES(?,?,?,?,?)",
                (conv_id, user_id, title or "新对话", now, now),
            )
            self.conn.commit()
        return {"id": conv_id, "title": title or "新对话", "created_at": now, "updated_at": now}

    def get_conversation(self, conv_id, user_id):
        with self.lock:
            row = self.conn.execute(
                "SELECT * FROM conversations WHERE id=? AND user_id=?", (conv_id, user_id)
            ).fetchone()
            if not row:
                return None
            return {"id": row["id"], "title": row["title"],
                    "created_at": row["created_at"], "updated_at": row["updated_at"]}

    def get_messages(self, conv_id, limit=None):
        with self.lock:
            if limit:
                rows = self.conn.execute(
                    "SELECT * FROM (SELECT * FROM messages WHERE conversation_id=? "
                    "ORDER BY created_at DESC LIMIT ?) ORDER BY created_at ASC",
                    (conv_id, limit),
                ).fetchall()
            else:
                rows = self.conn.execute(
                    "SELECT * FROM messages WHERE conversation_id=? ORDER BY created_at ASC", (conv_id,)
                ).fetchall()
            return [{"id": r["id"], "role": r["role"], "content": r["content"],
                     "reasoning": r["reasoning"], "meta": r["meta"],
                     "created_at": r["created_at"]} for r in rows]

    def add_message(self, conv_id, user_id, role, content, reasoning=None, meta=None):
        msg_id = uuid.uuid4().hex
        now = int(time.time())
        with self.lock:
            self.conn.execute(
                "INSERT INTO messages(id, conversation_id, user_id, role, content, reasoning, meta, created_at) "
                "VALUES(?,?,?,?,?,?,?,?)",
                (msg_id, conv_id, user_id, role, content, reasoning, meta, now),
            )
            self.conn.execute("UPDATE conversations SET updated_at=? WHERE id=?", (now, conv_id))
            self.conn.commit()
        return {"id": msg_id, "role": role, "content": content,
                "reasoning": reasoning, "meta": meta, "created_at": now}

    def rename_conversation(self, conv_id, user_id, title):
        with self.lock:
            self.conn.execute("UPDATE conversations SET title=? WHERE id=? AND user_id=?",
                              (title, conv_id, user_id))
            self.conn.commit()
        return self.get_conversation(conv_id, user_id)

    def delete_conversation(self, conv_id, user_id):
        with self.lock:
            self.conn.execute("DELETE FROM messages WHERE conversation_id=?", (conv_id,))
            self.conn.execute("DELETE FROM conversations WHERE id=? AND user_id=?", (conv_id, user_id))
            self.conn.commit()
        return True

    def count_messages(self, conv_id):
        with self.lock:
            return self.conn.execute("SELECT COUNT(*) FROM messages WHERE conversation_id=?",
                                     (conv_id,)).fetchone()[0]
