#!/usr/bin/env python3
# ChatYUE 服务端 v2 自测：register/login/resume/history/conversation CRUD/chat 三档/
# ping/agents.list/avatar.get/image.generate/agent.chat/mozhou/老 Cookie 恢复。
# 运行：python3 /opt/chatyue-tcp/test_v2.py [--url ws://127.0.0.1:24514/chatyue]
import argparse
import asyncio
import base64
import json
import os
import sqlite3
import sys
import time
import uuid

import aiohttp

CONFIG_PATH = "/opt/chatyue-tcp/config.json"
TABLES = ("users", "conversations", "messages", "sessions")

RESULTS = []


def report(name, ok, detail=""):
    RESULTS.append((name, ok))
    mark = "PASS" if ok else "FAIL"
    line = "[%s] %s" % (mark, name)
    if detail:
        line += " | " + detail
    print(line, flush=True)


def db_counts(db_path):
    conn = sqlite3.connect(db_path)
    out = {}
    for table in TABLES:
        out[table] = conn.execute("SELECT COUNT(*) FROM %s" % table).fetchone()[0]
    conn.close()
    return out


def old_session_token(db_path):
    conn = sqlite3.connect(db_path)
    row = conn.execute(
        "SELECT token FROM sessions WHERE expires_at>? ORDER BY last_seen DESC LIMIT 1",
        (int(time.time()),)).fetchone()
    conn.close()
    return row[0] if row else None


class Client(object):
    def __init__(self, ws):
        self.ws = ws

    async def call(self, req_type, data, terminals, on_event=None, timeout=600):
        req_id = uuid.uuid4().hex[:8]
        await self.ws.send_str(json.dumps(
            {"v": 2, "id": req_id, "type": req_type, "data": data},
            ensure_ascii=False))
        events = []
        while True:
            msg = await self.ws.receive(timeout=timeout)
            if msg.type == aiohttp.WSMsgType.TEXT:
                obj = json.loads(msg.data)
                if obj.get("id") != req_id:
                    continue
                events.append(obj)
                if on_event:
                    on_event(obj)
                if obj.get("type") in terminals:
                    return obj, events
            elif msg.type in (aiohttp.WSMsgType.CLOSED, aiohttp.WSMsgType.ERROR):
                raise ConnectionError("连接已关闭")

    async def drain_sync(self, req_id):
        conversations = 0
        messages = 0
        while True:
            msg = await self.ws.receive(timeout=600)
            if msg.type != aiohttp.WSMsgType.TEXT:
                continue
            obj = json.loads(msg.data)
            if obj.get("id") != req_id:
                continue
            if obj["type"] == "sync.conversation":
                conversations += 1
                messages += len(obj["data"].get("messages") or [])
            elif obj["type"] in ("sync.done", "error"):
                return obj, conversations, messages


async def run(url, db_path):
    before = db_counts(db_path)
    print("== 改动前/启动前行数: %s" % json.dumps(before), flush=True)

    username = "v2test_%d" % int(time.time())
    password = "test123456"
    cookie = None

    session = aiohttp.ClientSession()
    ws = await session.ws_connect(url, heartbeat=30, max_msg_size=8 * 1024 * 1024)
    c = Client(ws)

    # 1. register
    t0 = time.time()
    msg, _ = await c.call("register",
                           {"username": username, "password": password, "nickname": "v2测试"},
                           ("auth.ok", "error"))
    ok = msg["type"] == "auth.ok"
    if ok:
        cookie = msg["data"]["cookie"]
        await c.drain_sync(msg["id"])
    report("register", ok, "耗时 %.2fs" % (time.time() - t0) if ok else json.dumps(msg, ensure_ascii=False))

    # 2. login
    t0 = time.time()
    msg, _ = await c.call("login", {"username": username, "password": password},
                          ("auth.ok", "error"))
    ok = msg["type"] == "auth.ok"
    if ok:
        cookie = msg["data"]["cookie"]
        await c.drain_sync(msg["id"])
    report("login", ok, "耗时 %.2fs" % (time.time() - t0) if ok else json.dumps(msg, ensure_ascii=False))

    # 3. resume
    t0 = time.time()
    msg, _ = await c.call("resume", {"cookie": cookie}, ("auth.ok", "error"))
    ok = msg["type"] == "auth.ok"
    if ok:
        await c.drain_sync(msg["id"])
    report("resume", ok, "耗时 %.2fs" % (time.time() - t0) if ok else json.dumps(msg, ensure_ascii=False))

    # 4. history 列表
    msg, _ = await c.call("history", {"cookie": cookie}, ("history.ok", "error"))
    convs = (msg.get("data") or {}).get("conversations") or []
    report("history.list", msg["type"] == "history.ok", "会话 %d 个" % len(convs))

    # 5. conversation.create
    msg, _ = await c.call("conversation.create", {"cookie": cookie, "title": "v2 自测"},
                          ("conversation.ok", "error"))
    conv = (msg.get("data") or {}).get("conversation") or {}
    conv_id = conv.get("id")
    report("conversation.create", msg["type"] == "conversation.ok" and bool(conv_id),
           "conv_id=%s" % conv_id)

    # 6. conversation.rename
    msg, _ = await c.call("conversation.rename",
                          {"cookie": cookie, "conversation_id": conv_id, "title": "v2 改名"},
                          ("conversation.ok", "error"))
    report("conversation.rename", msg["type"] == "conversation.ok" and
           (msg.get("data") or {}).get("conversation", {}).get("title") == "v2 改名")

    convs_in = []

    def chat_event(msg):
        if msg["type"] == "chat.search":
            convs_in.append(len(msg["data"].get("results") or []))

    # 7. chat thinking
    t0 = time.time()
    msg, _ = await c.call("chat", {"cookie": cookie, "conversation_id": conv_id,
                                   "content": "用一句话说明秋季落叶的原因", "mode": "thinking"},
                          ("chat.done", "chat.error", "error"), on_event=chat_event)
    done = msg.get("data") or {}
    ok = msg["type"] == "chat.done" and bool(done.get("content"))
    report("chat(thinking)", ok, "耗时 %.2fs 正文 %d 字" % (time.time() - t0, len(done.get("content") or "")))

    # 8. chat fast
    t0 = time.time()
    msg, _ = await c.call("chat", {"cookie": cookie, "conversation_id": conv_id,
                                   "content": "列出三个常用的 HTTP 方法", "mode": "fast"},
                          ("chat.done", "chat.error", "error"))
    done = msg.get("data") or {}
    ok = msg["type"] == "chat.done" and bool(done.get("content"))
    report("chat(fast)", ok, "耗时 %.2fs 正文 %d 字" % (time.time() - t0, len(done.get("content") or "")))

    # 9. chat search=true
    t0 = time.time()
    msg, _ = await c.call("chat", {"cookie": cookie, "conversation_id": conv_id,
                                   "content": "最近一条关于人工智能的公开新闻", "search": True},
                          ("chat.done", "chat.error", "error"), on_event=chat_event)
    done = msg.get("data") or {}
    search_n = convs_in[-1] if convs_in else 0
    ok = msg["type"] == "chat.done" and bool(done.get("content"))
    report("chat(search=true)", ok, "耗时 %.2fs 检索 %d 条 正文 %d 字" %
           (time.time() - t0, search_n, len(done.get("content") or "")))

    # 10. ping
    t0 = time.time()
    msg, _ = await c.call("ping", {"cookie": cookie}, ("pong", "error"))
    report("ping", msg["type"] == "pong", "耗时 %.2fs" % (time.time() - t0))

    # 11. agents.list
    t0 = time.time()
    msg, _ = await c.call("agents.list", {"cookie": cookie}, ("agents.ok", "error"))
    agents = (msg.get("data") or {}).get("agents") or []
    payload_len = len(json.dumps(msg, ensure_ascii=False).encode("utf-8"))
    expect_ids = ["mozhou", "qingwu", "bailu", "yantai"]
    ok = msg["type"] == "agents.ok" and [a["id"] for a in agents] == expect_ids and payload_len < 200 * 1024
    report("agents.list", ok, "智能体 %d 个 报文 %d 字节 (<200KB) 耗时 %.2fs" %
           (len(agents), payload_len, time.time() - t0))

    # 12. avatar.get x4
    for agent in agents:
        aid = agent["id"]
        t0 = time.time()
        msg, _ = await c.call("avatar.get", {"cookie": cookie, "id": aid},
                              ("avatar.ok", "avatar.error", "error"))
        if msg["type"] != "avatar.ok":
            report("avatar.get(%s)" % aid, False, json.dumps(msg, ensure_ascii=False))
            continue
        b64 = msg["data"]["b64"]
        raw = base64.b64decode(b64)
        magic = raw[:8].hex()
        is_jpeg = raw[:3] == b"\xff\xd8\xff"
        ok = is_jpeg and len(raw) > 20 * 1024
        report("avatar.get(%s)" % aid, ok,
               "b64 长度 %d 图片 %d 字节 魔数 %s 耗时 %.2fs" %
               (len(b64), len(raw), magic, time.time() - t0))

    # 13. image.generate
    t0 = time.time()
    msg, _ = await c.call("image.generate",
                          {"cookie": cookie, "prompt": "抽象青绿色植物叶脉纹理，柔和自然光，无人物无文字"},
                          ("image.ok", "image.error", "error"))
    if msg["type"] != "image.ok":
        report("image.generate", False, json.dumps(msg, ensure_ascii=False))
    else:
        b64 = msg["data"]["b64"]
        raw = base64.b64decode(b64)
        magic = raw[:8].hex()
        ok = raw[:3] == b"\xff\xd8\xff" and len(raw) > 1024
        report("image.generate", ok,
               "mime=%s b64 长度 %d 图片 %d 字节 魔数 %s 耗时 %.2fs" %
               (msg["data"].get("mime"), len(b64), len(raw), magic, time.time() - t0))

    # 14. agent.chat(mozhou)
    t0 = time.time()
    agent_answer = []

    def agent_event(msg):
        if msg["type"] == "chat.delta":
            agent_answer.append(msg["data"].get("content") or "")

    msg, events = await c.call(
        "agent.chat",
        {"cookie": cookie, "agent_id": "mozhou", "conversation_id": conv_id,
         "content": "用三句话说明写长文时为什么要先搭骨架再填细节"},
        ("chat.done", "chat.error", "error"), on_event=agent_event)
    done = msg.get("data") or {}
    start = next((e for e in events if e["type"] == "chat.start"), None)
    start_agent = (start.get("data") or {}).get("agent_id") if start else None
    ok = (msg["type"] == "chat.done" and bool(done.get("content")) and
          done.get("agent_id") == "mozhou" and start_agent == "mozhou")
    report("agent.chat(mozhou)", ok,
           "耗时 %.2fs 正文 %d 字 start.agent_id=%s done.agent_id=%s" %
           (time.time() - t0, len(done.get("content") or ""), start_agent, done.get("agent_id")))

    # 15. history 拉回，确认落库
    msg, _ = await c.call("history", {"cookie": cookie, "conversation_id": conv_id},
                          ("history.ok", "error"))
    msgs = (msg.get("data") or {}).get("messages") or []
    last = msgs[-1] if msgs else {}
    ok = msg["type"] == "history.ok" and bool(last.get("content"))
    report("history.persist", ok, "会话消息 %d 条 末条角色=%s 字数=%d" %
           (len(msgs), last.get("role"), len(last.get("content") or "")))

    # 16. conversation.delete
    msg, _ = await c.call("conversation.delete", {"cookie": cookie, "conversation_id": conv_id},
                          ("conversation.ok", "error"))
    report("conversation.delete", msg["type"] == "conversation.ok")

    await ws.close()
    await session.close()

    # 17. 老 Cookie 恢复（改动前已存在的会话令牌）
    token = old_session_token(db_path)
    if not token:
        report("old.cookie.resume", False, "库内无有效旧会话")
    else:
        session2 = aiohttp.ClientSession()
        ws2 = await session2.ws_connect(url, heartbeat=30, max_msg_size=8 * 1024 * 1024)
        c2 = Client(ws2)
        msg, _ = await c2.call("resume", {"cookie": token}, ("auth.ok", "error"))
        ok = msg["type"] == "auth.ok"
        if ok:
            await c2.drain_sync(msg["id"])
        report("old.cookie.resume", ok, "老 Cookie 恢复 %s" % ("成功" if ok else json.dumps(msg, ensure_ascii=False)))
        await ws2.close()
        await session2.close()

    after = db_counts(db_path)
    print("== 改动后行数: %s" % json.dumps(after), flush=True)
    row_ok = all(after[t] >= before[t] for t in TABLES)
    report("data.rows.not.decreased", row_ok,
           "对比: " + ", ".join("%s %d->%d" % (t, before[t], after[t]) for t in TABLES))

    failed = [n for n, ok in RESULTS if not ok]
    print("\n== 汇总: %d/%d PASS" % (len(RESULTS) - len(failed), len(RESULTS)), flush=True)
    if failed:
        print("FAIL 项: %s" % ", ".join(failed), flush=True)
        return 1
    return 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", default="ws://127.0.0.1:24514/chatyue")
    args = parser.parse_args()
    with open(CONFIG_PATH) as f:
        cfg = json.load(f)
    db_path = cfg["server"]["db_path"]
    loop = asyncio.get_event_loop()
    return loop.run_until_complete(run(args.url, db_path))


if __name__ == "__main__":
    sys.exit(main())
