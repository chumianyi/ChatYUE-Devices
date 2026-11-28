# ChatYUE TCP 协议 v1 / v2（WebSocket over 24512）

## 连接

- 地址：`ws://YOUR_HOST:24512/chatyue`
- 底层 TCP，应用层为 WebSocket 文本帧，每帧一个嵌套 JSON 报文
- 健康检查：`GET http://YOUR_HOST:24512/chatyue/health`（非 Upgrade 请求返回 426）
- 建议：客户端断线自动重连；服务端心跳 30 秒

## 报文信封

```json
{"v":1,"id":"客户端请求id","type":"请求类型","data":{...}}
```

服务端返回同结构，`id` 原样回传，`v` 原样回传，`type` 为 `xxx.ok` / `error` / 事件类型。`data` 内可继续嵌套。

## 类型总览

| 请求 | 作用 |
|---|---|
| `register` | 注册并直接登录 |
| `login` | 登录，返回 Cookie 并同步历史 |
| `resume` | 用已有 Cookie 恢复登录并同步 |
| `logout` | 注销当前 Cookie |
| `history` | 拉取会话列表或单个会话消息 |
| `conversation.create` | 新建会话 |
| `conversation.rename` | 重命名会话 |
| `conversation.delete` | 删除会话 |
| `chat` | 发送消息，流式返回；`regen=true` 表示重新生成 |
| `ping` | 心跳，返回 `pong` |

## 注册 / 登录

```json
{"v":1,"id":"1","type":"register","data":{"username":"chumian","password":"123456","nickname":"初眠"}}
```

- 用户名 3-32 位，支持中英文、数字、`_` `.` `-`
- 密码 6-64 位
- 账号密码注册后可直接用于登录

返回：

```json
{"v":1,"id":"1","type":"auth.ok","data":{
  "cookie":"<48位十六进制令牌>",
  "user":{"id":1,"username":"chumian","nickname":"初眠","created_at":1790000000},
  "expires_in":2592000,
  "is_new":true
}}
```

`login` / `resume` / `register` 成功后紧接着推送历史：

```json
{"type":"sync.conversation","data":{"conversation":{"id":"...","title":"...","created_at":...,"updated_at":...},
 "messages":[{"id":"...","role":"user","content":"...","reasoning":null,"meta":null,"created_at":...}]}}
{"type":"sync.done","data":{"conversations":3,"messages":57}}
```

Cookie 有效期 30 天，存服务端 SQLite，支持多端同时在线。图片不落库，`attachments` 只回显数量。

## 对话

```json
{"v":1,"id":"7","type":"chat","data":{
  "cookie":"...",
  "conversation_id":"可空，空则自动新建",
  "content":"帮我总结一下今天的科技新闻",
  "mode":"thinking",
  "search":true,
  "search_query":"可选，默认用 content 检索",
  "attachments":[{"type":"image","name":"a.jpg"}]
}}
```

`mode`：`thinking` → `GLM-4.1V-Thinking-Flash`；`fast` → `glm-4.7-flash`。

事件顺序：

1. `chat.search`（仅 `search=true`，返回 Bing 结果）
2. `chat.start`：`{conversation_id,user_message_id,model,mode,search,attachments}`
3. `chat.reasoning`：思考过程增量（thinking 模式）
4. `chat.delta`：正文增量
5. `chat.done`：`{conversation_id,message_id,content,reasoning,search,title}`

失败：

```json
{"v":1,"id":"7","type":"chat.error","data":{"code":"llm_error","message":"模型调用失败"}}
```

Bing 结果结构：

```json
{"type":"chat.search","data":{"results":[
  {"title":"标题","url":"https://...","snippet":"摘要"}
],"error":"可选"}}
```

检索结果作为 system 上下文交给模型，要求“依据资料回答、资料不足要说明”。

## 错误码

| code | 含义 |
|---|---|
| `bad_json` | JSON 解析失败 |
| `unknown_type` | 未知请求类型 |
| `bad_request` | 参数不合法 |
| `auth` | Cookie 失效或账号密码错误 |
| `llm_error` | 上游模型失败 |
| `server_error` | 服务内部错误 |
| `too_large` | 单帧超过 8 MB |

## 连接示例（Python / aiohttp）

```python
import aiohttp, asyncio, json

async def main():
    async with aiohttp.ClientSession() as s:
        async with s.ws_connect("ws://YOUR_HOST:24512/chatyue") as ws:
            await ws.send_str(json.dumps({"v":1,"id":"1","type":"login",
                "data":{"username":"chumian","password":"123456"}}))
            async for msg in ws:
                print(msg.data)

asyncio.get_event_loop().run_until_complete(main())
```

完整可运行示例见 `/opt/chatyue-tcp/test_client.py`。

---

# v2 增量

v2 在 v1 之上纯增量：v1 全部类型、字段、错误码与事件序列不变；旧 users / conversations / messages 表结构与数据零改动，老 Cookie 30 天内继续有效。信封 `v` 取 2，服务端原样回传。

## 帧大小

单帧上限 8 MB（8388608 字节），base64 图片整帧发送，不走分片。超过上限按 `too_large` 处理。

## 云端智能体目录：`agents.list`

请求：

```json
{"v":2,"id":"10","type":"agents.list","data":{"cookie":"..."}}
```

响应 `agents.ok`，一次性下发 4 个云端智能体，列表内不含头像图片：

```json
{"v":2,"id":"10","type":"agents.ok","data":{"agents":[
  {"id":"mozhou","name":"墨舟","tagline":"长文写作与打磨",
   "system_prompt":"...","accent":"FF3E5C76","model":"thinking"},
  {"id":"qingwu","name":"青梧","tagline":"资料检索与事实核对",
   "system_prompt":"...","accent":"FF2F6F5E","model":"thinking"},
  {"id":"bailu","name":"白鹭","tagline":"代码与命令行",
   "system_prompt":"...","accent":"FF8A6A3B","model":"fast"},
  {"id":"yantai","name":"砚台","tagline":"结构与方案推演",
   "system_prompt":"...","accent":"FF7A4B3A","model":"thinking"}
]}}
```

字段说明：

| 字段 | 含义 |
|---|---|
| `id` | 智能体固定标识，`agent.chat` 与 `avatar.get` 用它定位 |
| `name` | 展示名 |
| `tagline` | 一句话定位 |
| `system_prompt` | 服务端组上下文使用的中文提示词，客户端可缓存展示 |
| `accent` | 主题色，`0xFFRRGGBB` 十六进制字符串 |
| `model` | 默认模型档位：`thinking` / `fast` |

## 头像：`avatar.get`

请求：

```json
{"v":2,"id":"11","type":"avatar.get","data":{"cookie":"...","id":"mozhou"}}
```

成功响应 `avatar.ok`：`b64` 为标准 base64（不带 `data:image` 前缀），JPEG 图片，单帧 ≤6 MB：

```json
{"v":2,"id":"11","type":"avatar.ok","data":{"id":"mozhou","b64":"/9j/4AA..."}}
```

失败响应 `avatar.error`：

```json
{"v":2,"id":"11","type":"avatar.error","data":{"code":"avatar_not_found","message":"智能体不存在"}}
```

| code | 含义 |
|---|---|
| `avatar_not_found` | `id` 不在 4 个云端智能体内 |
| `image_error` | 头像生成或读取失败 |

头像由图片模型生成后落盘到服务端 `/opt/chatyue-tcp/avatars/<id>.jpg`，之后只读缓存；服务重启不重新生成。图片缩到 ≤512×512、JPEG 质量 82 后落盘。

## 文生图：`image.generate`

请求：

```json
{"v":2,"id":"12","type":"image.generate","data":{
  "cookie":"...",
  "prompt":"雨后青石板巷，水墨写意风格",
  "size":"可选，默认 1024x1024"
}}
```

成功响应 `image.ok`：只回 base64 与 MIME，不回任何上游地址：

```json
{"v":2,"id":"12","type":"image.ok","data":{"b64":"/9j/4AA...","mime":"image/jpeg"}}
```

失败响应 `image.error`：

```json
{"v":2,"id":"12","type":"image.error","data":{"code":"image_error","message":"图片生成失败"}}
```

`prompt` 非空，最长 1000 字。`mime` 为上游返回的 Content-Type，缺省 `image/jpeg`。

## 云端智能体对话：`agent.chat`

与 v1 `chat` 同构，多一个必填 `agent_id`；其余字段（`cookie`、`content`、`conversation_id`、`mode`、`search`、`search_query`、`attachments`、`regen`）语义不变。

请求：

```json
{"v":2,"id":"13","type":"agent.chat","data":{
  "cookie":"...",
  "agent_id":"mozhou",
  "conversation_id":"可空，空则自动新建",
  "content":"把这段文字改写成一篇八百字的随笔",
  "mode":"可选，缺省用智能体默认 model",
  "search":false
}}
```

- 服务端用该智能体的 `system_prompt` 组上下文，忽略客户端传入的 `system`。
- `mode` 缺省时取智能体目录里的 `model`。
- 会话与消息照常落库，`history` 可拉回；assistant 消息 `meta` 内记录 `agent_id` 与检索结果。

事件序列与 v1 `chat` 完全一致：`chat.search` → `chat.start` → `chat.reasoning` → `chat.delta` → `chat.done`（或 `chat.error`）。`chat.start` 与 `chat.done` 额外带 `agent_id`：

```json
{"type":"chat.start","data":{"conversation_id":"...","user_message_id":"...",
  "model":"GLM-4.1V-Thinking-Flash","mode":"thinking","search":false,
  "attachments":0,"agent_id":"mozhou"}}
```

```json
{"type":"chat.done","data":{"conversation_id":"...","message_id":"...",
  "content":"...","reasoning":"...","search":[],"title":"...","agent_id":"mozhou"}}
```

失败与 v1 相同：

```json
{"v":2,"id":"13","type":"chat.error","data":{"code":"llm_error","message":"模型调用失败"}}
```

## v2 错误码补充

| code | 含义 |
|---|---|
| `avatar_not_found` | 头像请求的智能体不存在 |
| `image_error` | 图片或头像生成失败 |

## Python 客户端片段

```python
import aiohttp, asyncio, json, uuid, base64

URL = "ws://YOUR_HOST:24512/chatyue"

async def main():
    async with aiohttp.ClientSession() as s:
        async with s.ws_connect(URL, heartbeat=30, max_msg_size=8 * 1024 * 1024) as ws:
            async def call(req_type, data, terminals):
                req_id = uuid.uuid4().hex[:8]
                await ws.send_str(json.dumps(
                    {"v": 2, "id": req_id, "type": req_type, "data": data},
                    ensure_ascii=False))
                while True:
                    msg = await ws.receive(timeout=600)
                    if msg.type != aiohttp.WSMsgType.TEXT:
                        raise ConnectionError("连接已关闭")
                    obj = json.loads(msg.data)
                    if obj.get("id") != req_id:
                        continue
                    if obj.get("type") in terminals:
                        return obj

            reg = await call("register",
                             {"username": "demo_%d" % uuid.uuid4().hex[:6],
                              "password": "test123456"},
                             ("auth.ok", "error"))
            cookie = reg["data"]["cookie"]

            agents = await call("agents.list", {"cookie": cookie}, ("agents.ok", "error"))
            for agent in agents["data"]["agents"]:
                avatar = await call("avatar.get",
                                    {"cookie": cookie, "id": agent["id"]},
                                    ("avatar.ok", "avatar.error"))
                if avatar["type"] == "avatar.ok":
                    raw = base64.b64decode(avatar["data"]["b64"])

            async def chat_agent(agent_id, content):
                await ws.send_str(json.dumps(
                    {"v": 2, "id": uuid.uuid4().hex[:8], "type": "agent.chat",
                     "data": {"cookie": cookie, "agent_id": agent_id, "content": content}},
                    ensure_ascii=False))
                full = []
                while True:
                    msg = await ws.receive(timeout=600)
                    obj = json.loads(msg.data)
                    t = obj["type"]
                    if t == "chat.delta":
                        full.append(obj["data"].get("content") or "")
                    elif t == "chat.done":
                        return obj["data"], "".join(full)
                    elif t == "chat.error":
                        raise RuntimeError(obj["data"]["message"])

            done, answer = await chat_agent("mozhou", "用三句话介绍墨舟这个角色")

asyncio.get_event_loop().run_until_complete(main())


---

# v3 增量

v3 只新增两个请求类型与两个事件，v1/v2 全部语义不变。

## 本机智能体对话：`local.chat`

自建智能体在手机本地创建，服务端只做模型转发，不写会话、不写消息、不建智能体记录。

```json
{"v":3,"id":"21","type":"local.chat","data":{
  "cookie":"...",
  "system":"你是……",
  "messages":[{"role":"user","content":"上一句"},{"role":"assistant","content":"上一答"}],
  "content":"这一句",
  "mode":"thinking"
}}
```

- `system` 最长 4000 字；`messages` 最多取最近 20 条；`content` 非空。
- 事件与 `agent.chat` 同构：`chat.start` → `chat.reasoning` → `chat.delta` → `chat.done`，`conversation_id` 固定为 `"local"`，`done` 内 `local=true`。
- 失败：`chat.error`。

## 手机操控：`phone.act`

客户端把容器截图与任务发上来，服务端调用视觉模型，只回一个可执行动作。

客户端会用本机文字识别（ML Kit）把屏幕上的文字块连同像素框一起报上来，
服务端把清单编号化后交给模型，模型优先按编号点击，坐标由客户端用文字框中心精确算出，
不依赖模型估算像素位置——这是让点击真的落在目标上的关键。

```json
{"v":3,"id":"22","type":"phone.act","data":{
  "cookie":"...",
  "task":"打开设置并把亮度调到最高",
  "image":"<JPEG base64>",
  "width":720,"height":1560,
  "step":3,
  "history":["点击「设置」","滑动 (540, 900) → (540, 200)"],
  "elements":[
    {"id":1,"text":"设置","box":[196,246,296,306]},
    {"id":2,"text":"WLAN","box":[60,420,180,468]}
  ]
}}
```

`elements` 可省略；省略时服务端退化为纯视觉估坐标。

成功 `phone.action`：

```json
{"v":3,"id":"22","type":"phone.action","data":{
  "thought":"点设置",
  "action":{"type":"tap","x":246,"y":276,"target":"设置"},
  "step":3
}}
```

模型可以回 `{"type":"tap_element","id":1}`，服务端换算成该元素框中心后以 `tap` 下发，
并带上 `target` 便于界面显示「点击「设置」」。

动作类型：`tap{x,y}`、`long_press{x,y}`、`swipe{x1,y1,x2,y2}`、`key{name: home|back|recents|enter}`、`wait{ms}`、`done{summary}`。
坐标以截图左上角为原点，服务端已按 `width/height` 截断；模型给出的是 0-1000 归一化刻度，服务端负责换算。

失败：`phone.error`，`code` 为 `vision_error` 或 `bad_action`。

## 头像：`avatar.get`

请求：

```json
{"v":2,"id":"11","type":"avatar.get","data":{"cookie":"...","id":"mozhou"}}
```

成功响应 `avatar.ok`：`b64` 为标准 base64（不带 `data:image` 前缀），JPEG 图片，单帧 ≤6 MB：

```json
{"v":2,"id":"11","type":"avatar.ok","data":{"id":"mozhou","b64":"/9j/4AA..."}}
```

失败响应 `avatar.error`：

```json
{"v":2,"id":"11","type":"avatar.error","data":{"code":"avatar_not_found","message":"智能体不存在"}}
```

| code | 含义 |
|---|---|
| `avatar_not_found` | `id` 不在 4 个云端智能体内 |
| `image_error` | 头像生成或读取失败 |

头像由图片模型生成后落盘到服务端 `/opt/chatyue-tcp/avatars/<id>.jpg`，之后只读缓存；服务重启不重新生成。图片缩到 ≤512×512、JPEG 质量 82 后落盘。

## 文生图：`image.generate`

请求：

```json
{"v":2,"id":"12","type":"image.generate","data":{
  "cookie":"...",
  "prompt":"雨后青石板巷，水墨写意风格",
  "size":"可选，默认 1024x1024"
}}
```

成功响应 `image.ok`：只回 base64 与 MIME，不回任何上游地址：

```json
{"v":2,"id":"12","type":"image.ok","data":{"b64":"/9j/4AA...","mime":"image/jpeg"}}
```

失败响应 `image.error`：

```json
{"v":2,"id":"12","type":"image.error","data":{"code":"image_error","message":"图片生成失败"}}
```

`prompt` 非空，最长 1000 字。`mime` 为上游返回的 Content-Type，缺省 `image/jpeg`。

## 云端智能体对话：`agent.chat`

与 v1 `chat` 同构，多一个必填 `agent_id`；其余字段（`cookie`、`content`、`conversation_id`、`mode`、`search`、`search_query`、`attachments`、`regen`）语义不变。

请求：

```json
{"v":2,"id":"13","type":"agent.chat","data":{
  "cookie":"...",
  "agent_id":"mozhou",
  "conversation_id":"可空，空则自动新建",
  "content":"把这段文字改写成一篇八百字的随笔",
  "mode":"可选，缺省用智能体默认 model",
  "search":false
}}
```

- 服务端用该智能体的 `system_prompt` 组上下文，忽略客户端传入的 `system`。
- `mode` 缺省时取智能体目录里的 `model`。
- 会话与消息照常落库，`history` 可拉回；assistant 消息 `meta` 内记录 `agent_id` 与检索结果。

事件序列与 v1 `chat` 完全一致：`chat.search` → `chat.start` → `chat.reasoning` → `chat.delta` → `chat.done`（或 `chat.error`）。`chat.start` 与 `chat.done` 额外带 `agent_id`：

```json
{"type":"chat.start","data":{"conversation_id":"...","user_message_id":"...",
  "model":"GLM-4.1V-Thinking-Flash","mode":"thinking","search":false,
  "attachments":0,"agent_id":"mozhou"}}
```

```json
{"type":"chat.done","data":{"conversation_id":"...","message_id":"...",
  "content":"...","reasoning":"...","search":[],"title":"...","agent_id":"mozhou"}}
```

失败与 v1 相同：

```json
{"v":2,"id":"13","type":"chat.error","data":{"code":"llm_error","message":"模型调用失败"}}
```

## v2 错误码补充

| code | 含义 |
|---|---|
| `avatar_not_found` | 头像请求的智能体不存在 |
| `image_error` | 图片或头像生成失败 |

## Python 客户端片段

```python
import aiohttp, asyncio, json, uuid, base64

URL = "ws://YOUR_HOST:24512/chatyue"

async def main():
    async with aiohttp.ClientSession() as s:
        async with s.ws_connect(URL, heartbeat=30, max_msg_size=8 * 1024 * 1024) as ws:
            async def call(req_type, data, terminals):
                req_id = uuid.uuid4().hex[:8]
                await ws.send_str(json.dumps(
                    {"v": 2, "id": req_id, "type": req_type, "data": data},
                    ensure_ascii=False))
                while True:
                    msg = await ws.receive(timeout=600)
                    if msg.type != aiohttp.WSMsgType.TEXT:
                        raise ConnectionError("连接已关闭")
                    obj = json.loads(msg.data)
                    if obj.get("id") != req_id:
                        continue
                    if obj.get("type") in terminals:
                        return obj

            reg = await call("register",
                             {"username": "demo_%d" % uuid.uuid4().hex[:6],
                              "password": "test123456"},
                             ("auth.ok", "error"))
            cookie = reg["data"]["cookie"]

            agents = await call("agents.list", {"cookie": cookie}, ("agents.ok", "error"))
            for agent in agents["data"]["agents"]:
                avatar = await call("avatar.get",
                                    {"cookie": cookie, "id": agent["id"]},
                                    ("avatar.ok", "avatar.error"))
                if avatar["type"] == "avatar.ok":
                    raw = base64.b64decode(avatar["data"]["b64"])

            async def chat_agent(agent_id, content):
                await ws.send_str(json.dumps(
                    {"v": 2, "id": uuid.uuid4().hex[:8], "type": "agent.chat",
                     "data": {"cookie": cookie, "agent_id": agent_id, "content": content}},
                    ensure_ascii=False))
                full = []
                while True:
                    msg = await ws.receive(timeout=600)
                    obj = json.loads(msg.data)
                    t = obj["type"]
                    if t == "chat.delta":
                        full.append(obj["data"].get("content") or "")
                    elif t == "chat.done":
                        return obj["data"], "".join(full)
                    elif t == "chat.error":
                        raise RuntimeError(obj["data"]["message"])

            done, answer = await chat_agent("mozhou", "用三句话介绍墨舟这个角色")

asyncio.get_event_loop().run_until_complete(main())


---

# v3 增量

v3 只新增两个请求类型与两个事件，v1/v2 全部语义不变。

## 本机智能体对话：`local.chat`

自建智能体在手机本地创建，服务端只做模型转发，不写会话、不写消息、不建智能体记录。

```json
{"v":3,"id":"21","type":"local.chat","data":{
  "cookie":"...",
  "system":"你是……",
  "messages":[{"role":"user","content":"上一句"},{"role":"assistant","content":"上一答"}],
  "content":"这一句",
  "mode":"thinking"
}}
```

- `system` 最长 4000 字；`messages` 最多取最近 20 条；`content` 非空。
- 事件与 `agent.chat` 同构：`chat.start` → `chat.reasoning` → `chat.delta` → `chat.done`，`conversation_id` 固定为 `"local"`，`done` 内 `local=true`。
- 失败：`chat.error`。

## 手机操控：`phone.act`

客户端把容器截图与任务发上来，服务端调用视觉模型，只回一个可执行动作。

```json
{"v":3,"id":"22","type":"phone.act","data":{
  "cookie":"...",
  "task":"打开设置并把亮度调到最高",
  "image":"<JPEG base64>",
  "width":720,"height":1560,
  "step":3,
  "history":["点击 (540, 1200)","滑动 (540, 900) → (540, 200)"]
}}
```

成功 `phone.action`：

```json
{"v":3,"id":"22","type":"phone.action","data":{
  "thought":"设置图标在第二行左侧",
  "action":{"type":"tap","x":180,"y":840},
  "step":3
}}
```

动作类型：`tap{x,y}`、`long_press{x,y}`、`swipe{x1,y1,x2,y2}`、`key{name: home|back|recents|enter}`、`wait{ms}`、`done{summary}`。坐标以截图左上角为原点，服务端已按 `width/height` 截断。

失败：`phone.error`，`code` 为 `vision_error` 或 `bad_action`。

## 头像

`avatars/<id>.jpg` 由 `cogview-3-flash` 生成后裁剪：去掉图片模型右下角的「AI生成」水印，再取中心正方形压到 512×512。头像内不含任何文字。
