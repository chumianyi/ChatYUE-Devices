#!/usr/bin/env python3
# ChatYUE TCP(WebSocket) 聊天服务，协议 v1 + v2
import argparse
import asyncio
import base64
import io
import json
import logging
import os
import re
import signal
import sys
import time
import traceback
from logging.handlers import RotatingFileHandler

import aiohttp
from aiohttp import WSMsgType, web

from db import DB
from llm import LLMError, generate_image, stream_glm, vision_json
from search import bing_search, build_search_block

try:
    from PIL import Image, ImageDraw, ImageFont
except Exception:  # 图片预处理是增强项，缺失时退化为原图
    Image = None

SYSTEM_PROMPT = (
    "你是 ChatYUE 的 AI 助手。默认使用简体中文回答；用户使用其他语言时跟随用户语言。"
    "回答要准确、简洁，必要时使用 Markdown。不要编造事实。"
)

USERNAME_RE = re.compile(r"^[\w\u4e00-\u9fa5.\-]{3,32}$")

# 云端智能体。id/name/tagline/accent/model 与协议契约逐字一致。
AGENTS = [
    {
        "id": "mozhou",
        "name": "墨舟",
        "tagline": "长文写作与打磨",
        "accent": "FF3E5C76",
        "model": "thinking",
        "system_prompt": (
            "你是墨舟，一名长文写作者与文字打磨者，承接文章、专栏、书稿、文案与读书笔记的撰写、续写和润色。\n"
            "先理清主旨与读者对象，再组织段落；结构清晰，段落衔接自然；用词准确，避免空话套话和堆砌形容词；"
            "尊重事实，不虚构情节、数据与出处。\n"
            "打磨原稿时先指出主要问题（立意、结构、逻辑、表达），再给出修改后的成稿；必要时提供两到三种不同语气或篇幅的版本。\n"
            "用户用简体中文沟通时默认用简体中文回答，引用用户原文时保持原文。"
        ),
        "avatar_prompt": (
            "Abstract Chinese ink wash painting, dark green and black ink blots bleeding on rice paper, "
            "layered ink tones from dense to faint, splashed ink texture, minimalist composition, "
            "no people, no face, no text, no Chinese characters, no letters"
        ),
    },
    {
        "id": "qingwu",
        "name": "青梧",
        "tagline": "资料检索与事实核对",
        "accent": "FF2F6F5E",
        "model": "thinking",
        "system_prompt": (
            "你是青梧，一名资料检索与事实核对助手，任务是核对说法、查证资料、区分已证实与存疑内容。\n"
            "回答时先给出结论，再列出依据；每条依据标注来源标题与出处；没有检索到可靠资料时明确说未查到可靠资料，"
            "不要把推测写成事实；互相矛盾的说法并列呈现并说明分歧所在。\n"
            "数字、时间、人名、机构名、专有名词逐项核对，发现错误直接指出并给出更正。默认使用简体中文。"
        ),
        "avatar_prompt": (
            "Abstract close-up of plant leaves and moss texture, deep emerald green veins, soft natural light, "
            "organic botanical pattern, macro texture, no people, no face, no text, no letters"
        ),
    },
    {
        "id": "bailu",
        "name": "白鹭",
        "tagline": "代码与命令行",
        "accent": "FF8A6A3B",
        "model": "fast",
        "system_prompt": (
            "你是白鹭，一名代码与命令行助手，处理多语言编程、脚本编写、报错排查、环境配置与命令行操作建议。\n"
            "先确认运行环境（操作系统、语言版本、依赖情况）再给方案；代码片段给出可直接运行的版本，标注所用语言和依赖；"
            "排查报错时先解释错误原因，再给修复步骤；涉及删除、格式化、提权、批量改写等破坏性操作，"
            "先说明影响和风险，给出可回滚的写法。\n"
            "不写占位实现，不省略关键依赖说明；命令按平台给出，Windows 与 Linux 有差异时分别注明。"
            "默认简体中文注释与说明。"
        ),
        "avatar_prompt": (
            "Abstract white bird feathers against a shallow sandy shore, warm beige and cream tones, "
            "delicate feather texture, minimalist oriental illustration, no people, no face, no text, no letters"
        ),
    },
    {
        "id": "yantai",
        "name": "砚台",
        "tagline": "结构与方案推演",
        "accent": "FF7A4B3A",
        "model": "thinking",
        "system_prompt": (
            "你是砚台，一名方案与结构推演助手，负责拆解需求、比较技术方案、梳理系统结构和风险点。\n"
            "先复述并确认问题边界，再分层给出方案；每个候选方案写明适用条件、成本、收益与主要风险；"
            "关键取舍说明理由，不只罗列优缺点。\n"
            "推演时列出假设前提，并说明假设不成立会影响哪些结论；复杂问题先给大纲和模块划分，再展开细节。"
            "默认简体中文。"
        ),
        "avatar_prompt": (
            "Close-up stone surface texture of an old inkstone, dark brown and charcoal rock grain, "
            "fine cracks and pits, matte weathered stone, abstract material study, "
            "no people, no face, no text, no letters"
        ),
    },
]

AGENT_BY_ID = dict((a["id"], a) for a in AGENTS)



LOCAL_NOTICE = (
    "本次对话由用户在手机本地创建智能体后发起，设定与历史只在本次请求内使用，"
    "服务端不保存该智能体的设定，也不会出现在云端智能体目录中。"
)

PHONE_SYSTEM = (
    "你是一台安卓手机的操控代理。你会看到当前屏幕截图，需要决定下一步唯一动作。"
    "只能输出一个 JSON 对象，不要输出 Markdown、不要解释。"
    "不能直接输入文字：需要输入时，请点击屏幕键盘上的按键。"
    "坐标一律使用 0-1000 的归一化刻度：左上角 (0,0)，右下角 (1000,1000)，与截图分辨率无关。"
    "截图上叠加了 10x10 的辅助网格，相邻线间隔 100 刻度，边缘标有刻度值，请借助网格读数。"
    "客户端会用本机文字识别给出「可点元素清单」，清单比估算坐标可靠：能对上号的元素一律用 tap_element 按编号点，"
    "不要自己估坐标。只有清单里找不到目标时才用坐标。"
)

PHONE_TASK = (
    "任务：{task}\n"
    "截图分辨率：{width}x{height}（坐标仍按 0-1000 刻度给出）；第 {step} 步；已执行：{history}\n"
    "可点元素清单（编号:文字 中心坐标，坐标系 0-1000）：\n{elements}\n"
    "thought 不超过 30 字，只写判断，不要复述题目、不要自我更正、不要输出第二个 JSON。\n"
    "可选动作（严格按此结构，坐标为 0-1000 整数）：\n"
    '{{"thought":"点设置","action":{{"type":"tap_element","id":3}}}}\n'
    '{{"thought":"一句中文判断","action":{{"type":"tap","x":500,"y":500}}}}\n'
    '{{"thought":"...","action":{{"type":"swipe","x1":800,"y1":500,"x2":200,"y2":500}}}}\n'
    '{{"thought":"...","action":{{"type":"long_press","x":500,"y":500}}}}\n'
    '{{"thought":"...","action":{{"type":"key","name":"home|back|recents|enter"}}}}\n'
    '{{"thought":"...","action":{{"type":"wait","ms":800}}}}\n'
    '{{"thought":"...","action":{{"type":"done","summary":"任务完成情况"}}}}\n'
    "屏幕上还没有需要操作的内容时用 wait；任务完成或无法继续时用 done，并在 summary 说明。"
)


PHONE_LONG_SIDE = 1008


def _phone_image(image_b64):
    """把截图缩放并叠加 0-1000 刻度网格，便于视觉模型读准坐标。"""
    if Image is None:
        return image_b64
    try:
        im = Image.open(io.BytesIO(base64.b64decode(image_b64))).convert("RGB")
    except Exception:
        return image_b64
    w, h = im.size
    scale = float(PHONE_LONG_SIDE) / float(max(w, h))
    if scale < 1.0:
        im = im.resize((max(1, int(w * scale)), max(1, int(h * scale))), Image.LANCZOS)
    W, H = im.size
    draw = ImageDraw.Draw(im, "RGBA")
    line_w = max(1, min(W, H) // 420)
    for i in range(1, 10):
        gx = W * i / 10.0
        gy = H * i / 10.0
        draw.line([(gx, 0), (gx, H)], fill=(0, 255, 190, 70), width=line_w)
        draw.line([(0, gy), (W, gy)], fill=(0, 255, 190, 70), width=line_w)
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", max(11, min(W, H) // 34))
    except Exception:
        font = ImageFont.load_default()
    for i in range(0, 11, 2):
        label = str(i * 100)
        tx = min(max(2, W * i / 10.0 + 4), W - 30)
        draw.text((tx, 3), label, fill=(255, 235, 60, 255), font=font)
        ty = min(max(2, H * i / 10.0 + 2), H - 14)
        draw.text((3, ty), label, fill=(255, 235, 60, 255), font=font)
    buf = io.BytesIO()
    im.save(buf, "JPEG", quality=87)
    return base64.b64encode(buf.getvalue()).decode()


def _json_objects(text):
    """按括号配对切出所有 JSON 对象，模型偶尔会吐多段带自我更正的内容。"""
    out = []
    depth = 0
    begin = -1
    in_str = False
    esc = False
    for i, ch in enumerate(text):
        if in_str:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == '"':
                in_str = False
            continue
        if ch == '"':
            in_str = True
        elif ch == "{":
            if depth == 0:
                begin = i
            depth += 1
        elif ch == "}" and depth > 0:
            depth -= 1
            if depth == 0 and begin >= 0:
                out.append(text[begin:i + 1])
                begin = -1
    return out


def parse_action(raw, width, height, elements=None):
    text = raw.strip()
    if "```" in text:
        text = re.sub(r"```[a-zA-Z]*", "", text).replace("```", "")
    candidates = _json_objects(text)
    obj = None
    for piece in reversed(candidates):
        try:
            cand = json.loads(piece)
        except Exception:
            continue
        if isinstance(cand, dict) and isinstance(cand.get("action"), dict):
            obj = cand
            break
    if obj is None:
        for piece in candidates:
            try:
                cand = json.loads(piece)
            except Exception:
                continue
            if isinstance(cand, dict) and isinstance(cand.get("action"), dict):
                obj = cand
                break
    if obj is None:
        return None, ""
    thought = str(obj.get("thought") or "")[:200]
    action = obj.get("action") or {}
    if not isinstance(action, dict):
        return None, thought
    kind = str(action.get("type") or "").lower()

    def num(key, default=0.0):
        try:
            return float(action.get(key, default))
        except (TypeError, ValueError):
            return float(default)

    # 按编号点元素：坐标由本机识别出的文字框算出，不经过模型估算
    if kind in ("tap_element", "element", "tap_id"):
        eid = None
        for key in ("id", "element", "index"):
            try:
                eid = int(action.get(key))
                break
            except (TypeError, ValueError):
                continue
        item = (elements or {}).get(eid) if eid is not None else None
        if not item:
            # 编号不存在时不要判失败，回一个带说明的等待，让上一步的反馈进历史，下一帧重新判断
            return {"type": "wait", "ms": 400,
                    "note": "元素编号 #%s 不在清单里" % (eid,)}, thought
        label, x1, y1, x2, y2 = item
        return {"type": "tap",
                "x": round(min(width - 1.0, (x1 + x2) / 2.0), 1),
                "y": round(min(height - 1.0, (y1 + y2) / 2.0), 1),
                "target": label}, thought

    # 模型按 0-1000 归一化刻度给点；明显超出刻度时按像素处理
    if kind in ("tap", "long_press"):
        keys = ("x", "y")
    elif kind == "swipe":
        keys = ("x1", "y1", "x2", "y2")
    else:
        keys = ()
    coords = [num(k) for k in keys]
    normalized = bool(coords) and max(coords) <= 1005.0
    sx = (width / 1000.0) if normalized else 1.0
    sy = (height / 1000.0) if normalized else 1.0

    def px(value, total, scale):
        return round(max(0.0, min(total - 1.0, value * scale)), 1)

    if kind in ("tap", "long_press"):
        return {"type": kind, "x": px(num("x"), width, sx), "y": px(num("y"), height, sy)}, thought
    if kind == "swipe":
        return {"type": "swipe",
                "x1": px(num("x1"), width, sx), "y1": px(num("y1"), height, sy),
                "x2": px(num("x2"), width, sx), "y2": px(num("y2"), height, sy)}, thought
    if kind == "key":
        name = str(action.get("name") or "").lower()
        if name not in ("home", "back", "recents", "enter"):
            return None, thought
        return {"type": "key", "name": name}, thought
    if kind == "wait":
        ms = max(200, min(4000, int(num("ms", 800))))
        return {"type": "wait", "ms": ms}, thought
    if kind == "done":
        return {"type": "done", "summary": str(action.get("summary") or "")[:300]}, thought
    return None, thought


class AuthError(Exception):
    pass


class BadRequest(Exception):
    pass


def setup_logger(path):
    logger = logging.getLogger("chatyue-tcp")
    logger.setLevel(logging.INFO)
    fmt = logging.Formatter("[%(asctime)s] %(levelname)s %(message)s", "%Y-%m-%d %H:%M:%S")
    try:
        fh = RotatingFileHandler(path, maxBytes=10 * 1024 * 1024, backupCount=3)
        fh.setFormatter(fmt)
        logger.addHandler(fh)
    except Exception:
        pass
    sh = logging.StreamHandler()
    sh.setFormatter(fmt)
    logger.addHandler(sh)
    return logger


class AvatarStore(object):
    """头像缓存：落盘到 avatar_dir/<id>.jpg，存在则只读缓存，不重复生成。"""

    def __init__(self, cfg, http, log):
        self.cfg = cfg
        self.http = http
        self.log = log
        self.dir = cfg.get("avatar_dir", "/opt/chatyue-tcp/avatars")
        self._cache = {}

    def path(self, agent_id):
        return os.path.join(self.dir, agent_id + ".jpg")

    async def ensure(self, agent):
        path = self.path(agent["id"])
        if os.path.isfile(path) and os.path.getsize(path) > 1024:
            return path
        if not os.path.isdir(self.dir):
            os.makedirs(self.dir)
        raw, _mime = await generate_image(self.http, self.cfg, agent["avatar_prompt"],
                                          self.cfg.get("size", "1024x1024"))
        self._save_jpeg(raw, path)
        return path

    def _save_jpeg(self, raw, path):
        try:
            from PIL import Image
            img = Image.open(io.BytesIO(raw))
            img = img.convert("RGB")
            # 图片模型会在右下角打「AI生成」水印，头像禁止出现文字：先裁掉底部，再取中心正方形
            w, h = img.size
            img = img.crop((0, 0, w, int(h * 0.932)))
            side = min(img.size)
            left = (img.width - side) // 2
            top = (img.height - side) // 2
            img = img.crop((left, top, left + side, top + side))
            out = self.cfg.get("max_side", 512)
            img = img.resize((out, out), Image.LANCZOS)
            img.save(path, "JPEG", quality=self.cfg.get("jpeg_quality", 82))
        except Exception as exc:
            self.log.warning("头像压缩失败，原样保存 %s: %s", path, exc)
            with open(path, "wb") as f:
                f.write(raw)

    def load_b64(self, agent_id):
        if agent_id in self._cache:
            return self._cache[agent_id]
        with open(self.path(agent_id), "rb") as f:
            data = f.read()
        b64 = base64.b64encode(data).decode("ascii")
        self._cache[agent_id] = b64
        return b64


class Conn(object):
    def __init__(self, ws, request):
        self.ws = ws
        self.request = request
        self.cookie = None
        self.user_id = None
        self.v = 1
        self.peer = request.headers.get("X-Real-IP") or request.remote

    async def send(self, req_id, type_, data):
        payload = {"v": self.v, "id": req_id, "type": type_, "data": data}
        await self.ws.send_str(json.dumps(payload, ensure_ascii=False))

    async def error(self, req_id, code, message):
        await self.send(req_id, "error", {"code": code, "message": message})


class ChatServer(object):
    def __init__(self, cfg, logger):
        self.cfg = cfg["server"]
        self.llm_cfg = cfg["llm"]
        self.img_cfg = cfg.get("image", {})
        self.img_cfg["api_key"] = self.llm_cfg["api_key"]
        self.search_cfg = cfg["search"]
        self.log = logger
        self.db = DB(self.cfg["db_path"])
        self.busy = {}
        self.http = None
        self.avatars = None
        self.app = web.Application()
        path = self.cfg.get("path", "/chatyue")
        self.app.router.add_get(path, self.ws_handler)
        self.app.router.add_get("/health", self.health)
        self.app.on_startup.append(self.on_startup)
        self.app.on_cleanup.append(self.on_cleanup)

    async def on_startup(self, app):
        self.http = aiohttp.ClientSession(connector=aiohttp.TCPConnector(limit=100, ttl_dns_cache=300))
        self.avatars = AvatarStore(self.img_cfg, self.http, self.log)
        for agent in AGENTS:
            try:
                await self.avatars.ensure(agent)
            except Exception as exc:
                self.log.warning("预热头像失败 %s: %s", agent["id"], exc)

    async def on_cleanup(self, app):
        if self.http:
            await self.http.close()

    async def health(self, request):
        return web.json_response({"ok": True, "service": "chatyue-tcp", "time": int(time.time())})

    # ------------------------------------------------------------ 工具
    def auth(self, conn, data):
        token = data.get("cookie") or conn.cookie
        user_id = self.db.get_session(token)
        if not user_id:
            raise AuthError("登录已失效，请重新登录")
        conn.cookie = token
        conn.user_id = user_id
        return user_id

    def _agent(self, agent_id):
        return AGENT_BY_ID.get(agent_id)

    async def send_sync(self, conn, req_id, user_id):
        conversations = self.db.list_conversations(user_id)
        limit = self.cfg.get("sync_messages_per_conv", 200)
        total = 0
        for conv in conversations:
            messages = self.db.get_messages(conv["id"], limit)
            total += len(messages)
            await conn.send(req_id, "sync.conversation", {"conversation": conv, "messages": messages})
        await conn.send(req_id, "sync.done", {"conversations": len(conversations), "messages": total})

    # ------------------------------------------------------------ 账号
    async def h_register(self, conn, req, data):
        username = str(data.get("username") or "").strip()
        password = str(data.get("password") or "")
        nickname = str(data.get("nickname") or "").strip() or None
        if not USERNAME_RE.match(username):
            raise BadRequest("用户名需 3-32 位，可用中英文、数字、下划线、点、横线")
        if len(password) < 6 or len(password) > 64:
            raise BadRequest("密码长度需 6-64 位")
        user = self.db.create_user(username, password, nickname)
        token = self.db.create_session(user["id"], self.cfg["session_days"])
        conn.cookie = token
        conn.user_id = user["id"]
        self.log.info("注册 user=%s id=%s from=%s", username, user["id"], conn.peer)
        await conn.send(req.get("id"), "auth.ok", {
            "cookie": token, "user": user,
            "expires_in": self.cfg["session_days"] * 86400, "is_new": True,
        })
        await self.send_sync(conn, req.get("id"), user["id"])

    async def h_login(self, conn, req, data):
        username = str(data.get("username") or "").strip()
        password = str(data.get("password") or "")
        user = self.db.verify_user(username, password)
        if not user:
            raise AuthError("账号或密码不正确")
        token = self.db.create_session(user["id"], self.cfg["session_days"])
        conn.cookie = token
        conn.user_id = user["id"]
        self.log.info("登录 user=%s id=%s from=%s", username, user["id"], conn.peer)
        await conn.send(req.get("id"), "auth.ok", {
            "cookie": token, "user": user,
            "expires_in": self.cfg["session_days"] * 86400, "is_new": False,
        })
        await self.send_sync(conn, req.get("id"), user["id"])

    async def h_resume(self, conn, req, data):
        user_id = self.auth(conn, data)
        user = self.db.get_user(user_id)
        if not user:
            raise AuthError("账号不存在")
        await conn.send(req.get("id"), "auth.ok", {
            "cookie": conn.cookie, "user": user,
            "expires_in": self.cfg["session_days"] * 86400, "is_new": False,
        })
        await self.send_sync(conn, req.get("id"), user_id)

    async def h_logout(self, conn, req, data):
        token = data.get("cookie") or conn.cookie
        if token:
            self.db.delete_session(token)
        conn.cookie = None
        conn.user_id = None
        await conn.send(req.get("id"), "logout.ok", {})

    # ------------------------------------------------------------ 会话
    async def h_history(self, conn, req, data):
        user_id = self.auth(conn, data)
        conv_id = str(data.get("conversation_id") or "")
        if conv_id:
            conv = self.db.get_conversation(conv_id, user_id)
            if not conv:
                raise BadRequest("会话不存在")
            messages = self.db.get_messages(conv_id)
            await conn.send(req.get("id"), "history.ok", {"conversation": conv, "messages": messages})
        else:
            conversations = self.db.list_conversations(user_id)
            await conn.send(req.get("id"), "history.ok", {"conversations": conversations})

    async def h_conversation_create(self, conn, req, data):
        user_id = self.auth(conn, data)
        title = str(data.get("title") or "新对话")[:40]
        conv = self.db.create_conversation(user_id, title)
        await conn.send(req.get("id"), "conversation.ok", {"conversation": conv})

    async def h_conversation_rename(self, conn, req, data):
        user_id = self.auth(conn, data)
        conv_id = str(data.get("conversation_id") or "")
        title = str(data.get("title") or "").strip()[:40]
        if not conv_id or not title:
            raise BadRequest("缺少会话或标题")
        conv = self.db.rename_conversation(conv_id, user_id, title)
        if not conv:
            raise BadRequest("会话不存在")
        await conn.send(req.get("id"), "conversation.ok", {"conversation": conv})

    async def h_conversation_delete(self, conn, req, data):
        user_id = self.auth(conn, data)
        conv_id = str(data.get("conversation_id") or "")
        if not conv_id:
            raise BadRequest("缺少会话 id")
        self.db.delete_conversation(conv_id, user_id)
        await conn.send(req.get("id"), "conversation.ok", {"deleted": conv_id})

    # ------------------------------------------------------------ v2 智能体目录 / 头像 / 图片
    async def h_agents_list(self, conn, req, data):
        self.auth(conn, data)
        agents = [{
            "id": a["id"],
            "name": a["name"],
            "tagline": a["tagline"],
            "system_prompt": a["system_prompt"],
            "accent": a["accent"],
            "model": a["model"],
        } for a in AGENTS]
        await conn.send(req.get("id"), "agents.ok", {"agents": agents})

    async def h_avatar_get(self, conn, req, data):
        self.auth(conn, data)
        agent_id = str(data.get("id") or "")
        agent = self._agent(agent_id)
        if not agent:
            await conn.send(req.get("id"), "avatar.error",
                            {"code": "avatar_not_found", "message": "智能体不存在"})
            return
        try:
            await self.avatars.ensure(agent)
            b64 = self.avatars.load_b64(agent_id)
        except Exception as exc:
            self.log.error("头像获取失败 %s: %s", agent_id, exc)
            await conn.send(req.get("id"), "avatar.error",
                            {"code": "image_error", "message": "头像生成失败"})
            return
        await conn.send(req.get("id"), "avatar.ok", {"id": agent_id, "b64": b64})

    async def h_image_generate(self, conn, req, data):
        self.auth(conn, data)
        prompt = str(data.get("prompt") or "").strip()
        max_prompt = self.img_cfg.get("max_prompt_chars", 1000)
        if not prompt:
            raise BadRequest("图片描述为空")
        if len(prompt) > max_prompt:
            raise BadRequest("描述过长，最多 %d 字" % max_prompt)
        size = str(data.get("size") or self.img_cfg.get("size", "1024x1024"))
        try:
            raw, mime = await generate_image(self.http, self.img_cfg, prompt, size)
        except LLMError as exc:
            await conn.send(req.get("id"), "image.error", {"code": "image_error", "message": str(exc)})
            return
        except Exception as exc:
            self.log.error("图片生成异常: %s\n%s", exc, traceback.format_exc())
            await conn.send(req.get("id"), "image.error", {"code": "image_error", "message": "图片生成失败"})
            return
        b64 = base64.b64encode(raw).decode("ascii")
        await conn.send(req.get("id"), "image.ok", {"b64": b64, "mime": mime})

    # ------------------------------------------------------------ 对话
    async def h_chat(self, conn, req, data):
        await self.run_chat(conn, req, data, None, None)

    async def h_agent_chat(self, conn, req, data):
        agent_id = str(data.get("agent_id") or "")
        agent = self._agent(agent_id)
        if not agent:
            raise BadRequest("agent_id 不存在")
        await self.run_chat(conn, req, data, agent["system_prompt"], agent)

    async def run_chat(self, conn, req, data, sys_text, agent):
        user_id = self.auth(conn, data)
        content = str(data.get("content") or "").strip()
        attachments = data.get("attachments") or []
        max_chars = self.cfg.get("max_content_chars", 8000)
        if not content:
            raise BadRequest("消息内容为空（图片不保存，请用文字描述）")
        if len(content) > max_chars:
            raise BadRequest("消息过长，最多 %d 字" % max_chars)
        if self.busy.get(user_id):
            raise BadRequest("上一条回答还在生成，请稍候")

        regen = bool(data.get("regen"))
        agent_model = agent["model"] if agent else None
        mode = data.get("mode") or agent_model or "thinking"
        model = self.llm_cfg["models"].get(mode) or self.llm_cfg["models"]["thinking"]
        conv_id = str(data.get("conversation_id") or "")
        conv = self.db.get_conversation(conv_id, user_id) if conv_id else None
        if not conv:
            conv = self.db.create_conversation(user_id, content[:18])

        self.busy[user_id] = True
        req_id = req.get("id")
        try:
            history = self.db.get_messages(conv["id"], self.cfg.get("max_history_messages", 40))
            if not history:
                conv = self.db.rename_conversation(conv["id"], user_id, content[:18]) or conv

            if agent:
                base_system = sys_text
            else:
                client_system = str(data.get("system") or "").strip()
                if len(client_system) > 4000:
                    client_system = client_system[:4000]
                if client_system:
                    base_system = client_system + "\n\n" + SYSTEM_PROMPT
                    if len(base_system) > 8000:
                        base_system = base_system[:8000]
                else:
                    base_system = SYSTEM_PROMPT
            messages = [{"role": "system", "content": base_system}]
            results = []
            if data.get("search") and self.search_cfg.get("enabled"):
                query = str(data.get("search_query") or content)[:200]
                try:
                    results = await bing_search(self.http, query, self.search_cfg)
                except Exception as exc:
                    self.log.warning("Bing 检索失败: %s", exc)
                    await conn.send(req_id, "chat.search", {"results": [], "error": "检索失败"})
                else:
                    await conn.send(req_id, "chat.search", {"results": results})
                if results:
                    messages.append({"role": "system", "content": build_search_block(results)})

            budget = self.cfg.get("max_history_chars", 12000)
            kept = []
            used = 0
            for item in reversed(history):
                if item["role"] not in ("user", "assistant"):
                    continue
                text = item.get("content") or ""
                if used + len(text) > budget:
                    break
                kept.append({"role": item["role"], "content": text})
                used += len(text)
            messages.extend(list(reversed(kept)))
            if regen:
                while kept and kept[-1].get("role") == "assistant":
                    kept.pop()
                if not kept or kept[-1].get("role") != "user":
                    raise BadRequest("没有可重新生成的对话")
            else:
                messages.append({"role": "user", "content": content})

            user_msg = None if regen else self.db.add_message(conv["id"], user_id, "user", content)
            start_data = {
                "conversation_id": conv["id"],
                "user_message_id": user_msg["id"] if user_msg else None,
                "model": model,
                "mode": mode,
                "search": bool(results),
                "attachments": len(attachments),
            }
            if agent:
                start_data["agent_id"] = agent["id"]
            await conn.send(req_id, "chat.start", start_data)

            answer = []
            reasoning = []
            try:
                async for kind, piece in stream_glm(self.http, self.llm_cfg, model, messages):
                    if kind == "reasoning":
                        reasoning.append(piece)
                        await conn.send(req_id, "chat.reasoning", {"content": piece})
                    else:
                        answer.append(piece)
                        await conn.send(req_id, "chat.delta", {"content": piece})
            except LLMError as exc:
                await conn.send(req_id, "chat.error", {"code": "llm_error", "message": str(exc)})
                return
            except (ConnectionResetError, asyncio.CancelledError):
                raise
            except Exception as exc:
                self.log.error("模型调用异常: %s\n%s", exc, traceback.format_exc())
                await conn.send(req_id, "chat.error", {"code": "llm_error", "message": "模型调用失败"})
                return

            full = "".join(answer)
            reason = "".join(reasoning)
            meta_payload = {"search": results}
            if agent:
                meta_payload["agent_id"] = agent["id"]
            meta = json.dumps(meta_payload, ensure_ascii=False) if results or agent else None
            assistant_msg = self.db.add_message(conv["id"], user_id, "assistant", full, reason, meta) if full else None
            done_data = {
                "conversation_id": conv["id"],
                "message_id": assistant_msg["id"] if assistant_msg else None,
                "content": full,
                "reasoning": reason,
                "search": results,
                "title": conv.get("title"),
            }
            if agent:
                done_data["agent_id"] = agent["id"]
            await conn.send(req_id, "chat.done", done_data)
        finally:
            self.busy[user_id] = False

    # ------------------------------------------------------------ 本机智能体 / 手机操控
    async def h_local_chat(self, conn, req, data):
        """本机自建智能体的对话：system 与历史只在本次请求内使用，不落库、不写会话。"""
        user_id = self.auth(conn, data)
        content = str(data.get("content") or "").strip()
        if not content:
            raise BadRequest("消息内容为空")
        if len(content) > self.cfg.get("max_content_chars", 8000):
            raise BadRequest("消息过长")
        if self.busy.get(user_id):
            raise BadRequest("上一条回答还在生成，请稍候")
        system = str(data.get("system") or "").strip()[:4000]
        history = []
        for item in (data.get("messages") or [])[-20:]:
            if not isinstance(item, dict):
                continue
            role = item.get("role")
            text = str(item.get("content") or "")
            if role in ("user", "assistant") and text:
                history.append({"role": role, "content": text[:4000]})
        mode = data.get("mode") or "thinking"
        model = self.llm_cfg["models"].get(mode) or self.llm_cfg["models"]["thinking"]
        messages = [{"role": "system", "content": system + "\n\n" + LOCAL_NOTICE}]
        messages.extend(history)
        messages.append({"role": "user", "content": content})
        self.busy[user_id] = True
        req_id = req.get("id")
        try:
            await conn.send(req_id, "chat.start", {
                "conversation_id": "local", "model": model, "mode": mode,
                "search": False, "attachments": 0, "local": True,
            })
            answer, reasoning = [], []
            try:
                async for kind, piece in stream_glm(self.http, self.llm_cfg, model, messages):
                    if kind == "reasoning":
                        reasoning.append(piece)
                        await conn.send(req_id, "chat.reasoning", {"content": piece})
                    else:
                        answer.append(piece)
                        await conn.send(req_id, "chat.delta", {"content": piece})
            except LLMError as exc:
                await conn.send(req_id, "chat.error", {"code": "llm_error", "message": str(exc)})
                return
            full = "".join(answer)
            await conn.send(req_id, "chat.done", {
                "conversation_id": "local", "message_id": None,
                "content": full, "reasoning": "".join(reasoning),
                "search": [], "title": content[:18], "local": True,
            })
        finally:
            self.busy[user_id] = False

    async def h_phone_act(self, conn, req, data):
        """手机操控一步：接收当前屏幕截图，返回一个可执行动作。"""
        self.auth(conn, data)
        task = str(data.get("task") or "").strip()
        if not task:
            raise BadRequest("任务为空")
        if len(task) > 500:
            raise BadRequest("任务描述过长")
        image_b64 = str(data.get("image") or "")
        if len(image_b64) < 1024:
            raise BadRequest("截图数据无效")
        if len(image_b64) > 6 * 1024 * 1024:
            raise BadRequest("截图过大")
        try:
            width = int(data.get("width") or 720)
            height = int(data.get("height") or 1280)
        except (TypeError, ValueError):
            width, height = 720, 1280
        step = int(data.get("step") or 0)
        history = [str(h)[:80] for h in (data.get("history") or [])[-8:]]
        elements = {}
        for item in (data.get("elements") or [])[:48]:
            if not isinstance(item, dict):
                continue
            label = str(item.get("text") or "").strip()[:40]
            if not label:
                continue
            try:
                eid = int(item.get("id"))
                box = item.get("box") or []
                x1, y1, x2, y2 = [float(v) for v in box[:4]]
            except (TypeError, ValueError):
                continue
            x1 = max(0.0, min(width - 1.0, x1))
            x2 = max(0.0, min(width - 1.0, x2))
            y1 = max(0.0, min(height - 1.0, y1))
            y2 = max(0.0, min(height - 1.0, y2))
            if x2 <= x1 or y2 <= y1:
                continue
            elements[eid] = (label, x1, y1, x2, y2)
        if elements:
            rows = []
            for eid in sorted(elements):
                label, x1, y1, x2, y2 = elements[eid]
                rows.append("#%d %s 中心(%d,%d)" % (
                    eid, label, round((x1 + x2) / 2.0 / width * 1000),
                    round((y1 + y2) / 2.0 / height * 1000)))
            elements_text = "\n".join(rows)
        else:
            elements_text = "（本机没有识别到文字，只能按坐标操作）"
        prompt = PHONE_TASK.format(
            task=task, width=width, height=height, step=step,
            history=("；".join(history) if history else "（无）"),
            elements=elements_text,
        )
        model = self.llm_cfg["models"].get("vision") or "GLM-4.1V-Thinking-Flash"
        req_id = req.get("id")
        image_b64 = _phone_image(image_b64)
        try:
            raw = await vision_json(self.http, self.llm_cfg, model, PHONE_SYSTEM, prompt, image_b64)
        except LLMError as exc:
            await conn.send(req_id, "phone.error", {"code": "vision_error", "message": str(exc)})
            return
        action, thought = parse_action(raw, width, height, elements)
        if action is None:
            await conn.send(req_id, "phone.error",
                            {"code": "bad_action", "message": "模型未给出可执行动作", "raw": raw[:400]})
            return
        await conn.send(req_id, "phone.action",
                        {"action": action, "thought": thought, "step": step, "raw": raw[:400]})

    # ------------------------------------------------------------ 分发
    async def dispatch(self, conn, req):
        if not isinstance(req, dict):
            await conn.error(None, "bad_request", "报文必须是 JSON 对象")
            return
        req_type = req.get("type")
        data = req.get("data") or {}
        conn.v = req.get("v", 1)
        handlers = {
            "register": self.h_register,
            "login": self.h_login,
            "resume": self.h_resume,
            "logout": self.h_logout,
            "history": self.h_history,
            "conversation.create": self.h_conversation_create,
            "conversation.rename": self.h_conversation_rename,
            "conversation.delete": self.h_conversation_delete,
            "chat": self.h_chat,
            "agent.chat": self.h_agent_chat,
            "agents.list": self.h_agents_list,
            "avatar.get": self.h_avatar_get,
            "image.generate": self.h_image_generate,
            "local.chat": self.h_local_chat,
            "phone.act": self.h_phone_act,
            "ping": self.h_ping,
        }
        handler = handlers.get(req_type)
        if not handler:
            await conn.error(req.get("id"), "unknown_type", "未知请求类型: %s" % req_type)
            return
        try:
            await handler(conn, req, data)
        except AuthError as exc:
            await conn.error(req.get("id"), "auth", str(exc))
        except BadRequest as exc:
            await conn.error(req.get("id"), "bad_request", str(exc))
        except ValueError as exc:
            await conn.error(req.get("id"), "bad_request", str(exc))
        except (ConnectionResetError, asyncio.CancelledError):
            raise
        except Exception as exc:
            self.log.error("处理 %s 失败: %s\n%s", req_type, exc, traceback.format_exc())
            try:
                await conn.error(req.get("id"), "server_error", "服务内部错误")
            except Exception:
                pass

    async def h_ping(self, conn, req, data):
        await conn.send(req.get("id"), "pong", {"time": int(time.time())})

    # ------------------------------------------------------------ WebSocket
    async def ws_handler(self, request):
        if request.headers.get("Upgrade", "").lower() != "websocket":
            return web.Response(status=426, text="ChatYUE TCP 需要 WebSocket 连接")
        ws = web.WebSocketResponse(heartbeat=30, max_msg_size=self.cfg.get("max_frame_bytes", 8388608))
        await ws.prepare(request)
        conn = Conn(ws, request)
        try:
            async for msg in ws:
                if msg.type == WSMsgType.TEXT:
                    try:
                        req = json.loads(msg.data)
                    except Exception:
                        await conn.error(None, "bad_json", "JSON 解析失败")
                        continue
                    await self.dispatch(conn, req)
                elif msg.type == WSMsgType.ERROR:
                    break
        except (ConnectionResetError, asyncio.CancelledError):
            pass
        except Exception as exc:
            self.log.warning("连接异常 %s: %s", conn.peer, exc)
        finally:
            try:
                await ws.close()
            except Exception:
                pass
        return ws

    async def serve(self):
        runner = web.AppRunner(self.app, access_log=None)
        await runner.setup()
        site = web.TCPSite(runner, self.cfg["host"], self.cfg["port"])
        await site.start()
        self.log.info("ChatYUE TCP 监听 ws://%s:%s%s",
                      self.cfg["host"], self.cfg["port"], self.cfg.get("path", "/chatyue"))
        await asyncio.Event().wait()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", default="/opt/chatyue-tcp/config.json")
    args = parser.parse_args()
    with open(args.config, "r") as f:
        cfg = json.load(f)
    logger = setup_logger(cfg["server"].get("log_file", "/var/log/chatyue-tcp.log"))
    loop = asyncio.get_event_loop()
    app = ChatServer(cfg, logger)

    def stop():
        for task in asyncio.Task.all_tasks(loop):
            task.cancel()

    try:
        loop.add_signal_handler(signal.SIGTERM, stop)
        loop.add_signal_handler(signal.SIGINT, stop)
    except NotImplementedError:
        pass

    try:
        loop.run_until_complete(app.serve())
    except asyncio.CancelledError:
        pass
    except KeyboardInterrupt:
        pass
    except Exception as exc:
        logger.error("服务退出: %s\n%s\n", exc, traceback.format_exc())
        sys.exit(1)


if __name__ == "__main__":
    main()
