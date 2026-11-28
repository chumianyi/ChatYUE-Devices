#!/usr/bin/env python3
# Bing 检索（只走 cn.bing.com 网页结果，解析 b_algo 列表）
import base64
import html
import re
import urllib.parse

HEADERS = {
    "User-Agent": ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                   "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"),
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    "Accept-Language": "zh-CN,zh;q=0.9,en;q=0.6",
}


def _clean(text):
    text = re.sub(r"<[^>]+>", "", text or "")
    text = html.unescape(text)
    return re.sub(r"\s+", " ", text).strip()


def _decode_bing_link(url):
    if "bing.com/ck/a" not in url:
        return url
    try:
        query = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        value = (query.get("u") or [""])[0]
        if value.startswith("a1"):
            value = value[2:]
            padding = "=" * (-len(value) % 4)
            raw = base64.urlsafe_b64decode(value + padding)
            return raw.decode("utf-8", "ignore")
    except Exception:
        pass
    return url


def parse_bing(page, top_n=5):
    items = []
    starts = [m.start() for m in re.finditer(r'<li class="b_algo"', page)]
    for index, start in enumerate(starts):
        end = starts[index + 1] if index + 1 < len(starts) else min(len(page), start + 6000)
        chunk = page[start:end]
        title_match = re.search(r'<h2[^>]*>\s*<a[^>]*href="([^"]+)"[^>]*>(.*?)</a>', chunk, re.S)
        if not title_match:
            continue
        url = html.unescape(title_match.group(1))
        title = _clean(title_match.group(2))
        snippet = ""
        for pattern in (r'<p[^>]*class="[^"]*b_lineclamp[^"]*"[^>]*>(.*?)</p>',
                        r'<p[^>]*>(.*?)</p>',
                        r'<div[^>]*class="[^"]*b_caption[^"]*"[^>]*>(.*?)</div>'):
            match = re.search(pattern, chunk, re.S)
            if match:
                snippet = _clean(match.group(1))
                if snippet:
                    break
        items.append({"title": title or url, "url": _decode_bing_link(url), "snippet": snippet[:400]})
        if len(items) >= top_n:
            break
    return items


async def bing_search(session, query, cfg):
    params = {"q": query, "form": "QBLH", "setlang": cfg.get("market", "zh-CN"), "cc": "CN"}
    timeout = cfg.get("timeout", 15)
    async with session.get(cfg["endpoint"], params=params, headers=HEADERS,
                           timeout=timeout, allow_redirects=True) as resp:
        page = await resp.text(errors="ignore")
    return parse_bing(page, cfg.get("top_n", 5))


def build_search_block(results):
    if not results:
        return ""
    lines = ["以下是刚刚通过 Bing 检索到的资料，请结合资料回答，并在合适的地方标注来源编号："]
    for index, item in enumerate(results, 1):
        lines.append("[%d] %s" % (index, item.get("title", "")))
        lines.append("链接: %s" % item.get("url", ""))
        if item.get("snippet"):
            lines.append("摘要: %s" % item["snippet"])
    lines.append("如果资料不足以回答，请明确说明，不要编造。")
    return "\n".join(lines)
