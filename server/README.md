# ChatYUE 云端服务（参考实现）

Python 3 + aiohttp 的 WebSocket 服务，负责账号、云端智能体目录、流式对话、图片生成与手机动作决策。只有模型密钥在这一侧，客户端不持有任何 Key。

## 文件

| 文件 | 作用 |
|---|---|
| `server.py` | WebSocket 分发、账号、会话、`agent.chat` / `local.chat` / `phone.act` |
| `llm.py` | GLM 流式对话、视觉 JSON、`cogview-3-flash` 生图 |
| `db.py` | SQLite：用户、会话、消息、Cookie |
| `search.py` | Bing 检索与上下文拼接 |
| `PROTOCOL.md` | v1 / v2 / v3 协议 |
| `config.example.json` | 配置模板（密钥留空） |
| `test_v2.py` | 端到端测试脚本 |

## 部署

```bash
python3 -m venv /opt/chatyue-tcp/venv
/opt/chatyue-tcp/venv/bin/pip install aiohttp pillow
cp config.example.json /opt/chatyue-tcp/config.json
# 填入 llm.api_key；host 保持 127.0.0.1，由 nginx 转发
/opt/chatyue-tcp/venv/bin/python /opt/chatyue-tcp/server.py --config /opt/chatyue-tcp/config.json
```

systemd：

```ini
[Unit]
Description=ChatYUE TCP chat service (WebSocket /chatyue)
After=network.target

[Service]
ExecStart=/opt/chatyue-tcp/venv/bin/python /opt/chatyue-tcp/server.py --config /opt/chatyue-tcp/config.json
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
```

nginx 反向代理（WebSocket）：

```nginx
location = /chatyue {
    proxy_pass http://127.0.0.1:24514/chatyue;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_read_timeout 900s;
    proxy_send_timeout 900s;
}
location /chatyue/ {
    proxy_pass http://127.0.0.1:24514/;
}
```

## 说明

- 云端智能体为代码内置的 4 个角色，头像首次启动时用图片模型生成，裁掉水印后落盘，之后只读缓存。
- `local.chat` 只做转发：系统提示词与历史不落库，云端目录里也不会出现自建智能体。
- `phone.act` 每步只返回一个动作，动作由客户端注入容器；服务端不保存截图。
