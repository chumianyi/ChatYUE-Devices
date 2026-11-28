#!/usr/bin/env python3
# 智谱 GLM 流式调用与图片生成
import json

import aiohttp


class LLMError(Exception):
    pass


async def stream_glm(session, cfg, model, messages):
    payload = {
        "model": model,
        "messages": messages,
        "stream": True,
        "temperature": cfg.get("temperature", 0.7),
    }
    headers = {
        "Authorization": "Bearer " + cfg["api_key"],
        "Content-Type": "application/json",
    }
    timeout = aiohttp.ClientTimeout(total=cfg.get("timeout", 600),
                                    sock_connect=cfg.get("connect_timeout", 20))
    try:
        async with session.post(cfg["url"], json=payload, headers=headers, timeout=timeout) as resp:
            if resp.status != 200:
                body = await resp.text(errors="ignore")
                raise LLMError("上游返回 HTTP %s: %s" % (resp.status, body[:300]))
            async for raw in resp.content:
                line = raw.decode("utf-8", "ignore").strip()
                if not line or not line.startswith("data:"):
                    continue
                data = line[5:].strip()
                if data == "[DONE]":
                    break
                try:
                    obj = json.loads(data)
                except Exception:
                    continue
                choices = obj.get("choices") or []
                if not choices:
                    continue
                delta = choices[0].get("delta") or {}
                reasoning = delta.get("reasoning_content") or ""
                content = delta.get("content") or ""
                if reasoning:
                    yield "reasoning", reasoning
                if content:
                    yield "content", content
    except aiohttp.ClientError as exc:
        raise LLMError("连接模型服务失败: %s" % exc)


async def generate_image(session, cfg, prompt, size):
    """调用图片模型，返回 (图片二进制, mime)。只在服务端下载，不向外暴露上游地址。"""
    headers = {
        "Authorization": "Bearer " + cfg["api_key"],
        "Content-Type": "application/json",
    }
    payload = {
        "model": cfg["model"],
        "prompt": prompt,
        "size": size or cfg.get("size", "1024x1024"),
    }
    timeout = aiohttp.ClientTimeout(total=cfg.get("timeout", 60),
                                    sock_connect=cfg.get("connect_timeout", 20))
    try:
        async with session.post(cfg["endpoint"], json=payload, headers=headers,
                                timeout=timeout) as resp:
            body = await resp.text(errors="ignore")
            if resp.status != 200:
                raise LLMError("图片上游返回 HTTP %s: %s" % (resp.status, body[:300]))
            try:
                obj = json.loads(body)
            except Exception:
                raise LLMError("图片上游返回非 JSON")
            items = obj.get("data") or []
            if not items or not items[0].get("url"):
                raise LLMError("图片上游未返回图片地址")
            url = items[0]["url"]
        async with session.get(url, timeout=timeout) as resp2:
            raw = await resp2.read()
            if resp2.status != 200 or not raw:
                raise LLMError("图片下载失败 HTTP %s" % resp2.status)
            mime = resp2.headers.get("Content-Type", "").split(";")[0].strip() or "image/jpeg"
            return raw, mime
    except aiohttp.ClientError as exc:
        raise LLMError("连接图片服务失败: %s" % exc)


async def vision_json(session, cfg, model, system, text, image_b64, mime="image/jpeg"):
    """把屏幕截图交给视觉模型，返回原始文本回答。图片只在此处发给上游，不落盘。"""
    data_url = "data:%s;base64,%s" % (mime or "image/jpeg", image_b64)
    payload = {
        "model": model,
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": [
                {"type": "image_url", "image_url": {"url": data_url}},
                {"type": "text", "text": text},
            ]},
        ],
        "temperature": 0.1,
        "stream": False,
    }
    headers = {"Authorization": "Bearer " + cfg["api_key"], "Content-Type": "application/json"}
    timeout = aiohttp.ClientTimeout(total=cfg.get("timeout", 600),
                                    sock_connect=cfg.get("connect_timeout", 20))
    try:
        async with session.post(cfg["url"], json=payload, headers=headers, timeout=timeout) as resp:
            body = await resp.text(errors="ignore")
            if resp.status != 200:
                raise LLMError("视觉模型返回 HTTP %s: %s" % (resp.status, body[:300]))
            obj = json.loads(body)
            choices = obj.get("choices") or []
            if not choices:
                raise LLMError("视觉模型未返回结果")
            msg = choices[0].get("message") or {}
            return (msg.get("content") or "").strip()
    except aiohttp.ClientError as exc:
        raise LLMError("连接视觉模型失败: %s" % exc)
