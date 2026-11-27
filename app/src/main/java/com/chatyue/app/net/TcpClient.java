package com.chatyue.app.net;

import android.content.Context;

import com.chatyue.app.data.Message;
import com.chatyue.app.data.Session;
import com.chatyue.app.data.SessionStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;

/**
 * ChatYUE TCP（WebSocket）客户端。
 *
 * 与 HTTP 版最大的区别：
 * 1. 每条连接都是一次一次性会话，登录 / 对话 / 注销互不影响；
 * 2. 对话必须带 Cookie，服务端按账号保存历史，客户端不重复上传上下文；
 * 3. 登录 / 注册成功后会推送 sync.conversation，本地按 remoteId 重建会话；
 * 4. 图片只传文件名计数，服务端不保存，也不能作为视觉输入。
 */
public final class TcpClient {

    public static final String HOST = "103.236.99.177";
    public static final int PORT = 24512;
    public static final String PATH = "/chatyue";
    public static final String HEALTH_URL = "http://103.236.99.177:24512/chatyue/health";

    private static int seq = 0;

    private TcpClient() {
    }

    private static synchronized String nextId() {
        seq++;
        return "c" + System.currentTimeMillis() + "-" + seq;
    }

    public interface AuthListener {
        void onAuth(String cookie, String username, String nickname, long userId, boolean isNew);

        void onProgress(int conversations, int messages);

        void onDone(int conversations, int messages);

        void onError(String message);
    }

    public interface SimpleListener {
        void onDone();

        void onError(String message);
    }

    public interface HealthListener {
        void onResult(boolean ok, String message, long costMs);
    }

    // ---------------------------------------------------------------- 登录 / 注册

    public static Request login(Context ctx, final String username, final String password,
                                final boolean register, final String nickname,
                                final AuthListener listener) {
        final Request req = new Request();
        final Context app = ctx.getApplicationContext();
        RequestQueue.get().submit(new Runnable() {
            public void run() {
                doAuth(app, username, password, register, nickname, listener, req, false);
            }
        });
        return req;
    }

    public static Request sync(Context ctx, final AuthListener listener) {
        final Request req = new Request();
        final Context app = ctx.getApplicationContext();
        RequestQueue.get().submit(new Runnable() {
            public void run() {
                doAuth(app, null, null, false, null, listener, req, true);
            }
        });
        return req;
    }

    private static void doAuth(Context ctx, String username, String password, boolean register,
                               String nickname, AuthListener listener, Request req, boolean resume) {
        WsClient ws = null;
        try {
            ws = new WsClient();
            ws.connect(HOST, PORT, PATH, 20000, 45000);
            req.bindSocket(ws.socketRef());

            JSONObject data = new JSONObject();
            String type;
            if (resume) {
                type = "resume";
                data.put("cookie", TcpAuth.cookie(ctx));
            } else if (register) {
                type = "register";
                data.put("username", username);
                data.put("password", password);
                if (nickname != null && nickname.length() > 0) data.put("nickname", nickname);
            } else {
                type = "login";
                data.put("username", username);
                data.put("password", password);
            }
            JSONObject env = envelope(type, data);
            ws.sendText(env.toString());

            int conversations = 0;
            int messages = 0;
            boolean authed = false;
            while (!req.isCancelled()) {
                String raw = ws.readText();
                JSONObject o = new JSONObject(raw);
                String t = o.optString("type", "");
                JSONObject d = o.optJSONObject("data");
                if (d == null) d = new JSONObject();

                if ("auth.ok".equals(t)) {
                    authed = true;
                    String cookie = d.optString("cookie", "");
                    JSONObject user = d.optJSONObject("user");
                    String uname = user == null ? username : user.optString("username", username);
                    String nick = user == null ? nickname : user.optString("nickname", "");
                    long uid = user == null ? 0 : user.optLong("id", 0);
                    if (cookie == null) cookie = "";
                    TcpAuth.setCookie(ctx, cookie);
                    TcpAuth.saveUser(ctx, uname, nick, uid);
                    listener.onAuth(cookie, uname, nick, uid, d.optBoolean("is_new", false));
                } else if ("sync.conversation".equals(t)) {
                    applyConversation(ctx, d);
                    JSONArray msgs = d.optJSONArray("messages");
                    conversations++;
                    messages += msgs == null ? 0 : msgs.length();
                    listener.onProgress(conversations, messages);
                } else if ("sync.done".equals(t)) {
                    listener.onDone(d.optInt("conversations", conversations),
                            d.optInt("messages", messages));
                    return;
                } else if ("error".equals(t)) {
                    String msg = d.optString("message", "请求失败");
                    if (!authed && "auth".equals(d.optString("code", ""))) {
                        TcpAuth.clear(ctx);
                    }
                    listener.onError(msg);
                    return;
                }
            }
            if (req.isCancelled()) listener.onError("已取消");
        } catch (Throwable e) {
            if (req.isCancelled()) {
                listener.onError("已取消");
                return;
            }
            if (e instanceof java.net.SocketTimeoutException) {
                listener.onError("连接超时，请检查网络后重试");
            } else {
                listener.onError(describe(e));
            }
        } finally {
            if (ws != null) ws.close();
        }
    }

    // ---------------------------------------------------------------- 注销

    public static Request logout(Context ctx, final SimpleListener listener) {
        final Request req = new Request();
        final Context app = ctx.getApplicationContext();
        final String cookie = TcpAuth.cookie(ctx);
        RequestQueue.get().submit(new Runnable() {
            public void run() {
                WsClient ws = null;
                try {
                    if (cookie.length() > 0) {
                        ws = new WsClient();
                        ws.connect(HOST, PORT, PATH, 15000, 20000);
                        req.bindSocket(ws.socketRef());
                        JSONObject data = new JSONObject();
                        data.put("cookie", cookie);
                        ws.sendText(envelope("logout", data).toString());
                        String raw = ws.readText();
                        JSONObject o = new JSONObject(raw);
                        if ("error".equals(o.optString("type", ""))) {
                            JSONObject d = o.optJSONObject("data");
                            listener.onError(d == null ? "注销失败" : d.optString("message", "注销失败"));
                            return;
                        }
                    }
                    TcpAuth.clear(app);
                    listener.onDone();
                } catch (Throwable e) {
                    // 服务端不可达也要允许本地退出，否则用户会被 Cookie 卡住。
                    TcpAuth.clear(app);
                    listener.onDone();
                } finally {
                    if (ws != null) ws.close();
                }
            }
        });
        return req;
    }

    // ---------------------------------------------------------------- 对话

    public static Request chat(Context ctx, final Session session, final String content,
                               final String mode, final boolean search, final String system,
                               final ArrayList<String> attachmentNames,
                               final ChatClient.Callback cb, final ChatClient.SearchAware searchAware,
                               final boolean regenerate) {
        final Request req = new Request();
        final Context app = ctx.getApplicationContext();
        final String cookie = TcpAuth.cookie(ctx);
        RequestQueue.get().submit(new Runnable() {
            public void run() {
                if (cookie.length() == 0) {
                    cb.onError("请先登录 ChatYUE 账号", "no_cookie", false);
                    return;
                }
                if (content == null || content.trim().length() == 0) {
                    cb.onError("图片不会上传到服务器，请用文字描述图片内容", "image_not_saved", false);
                    return;
                }
                WsClient ws = null;
                boolean finished = false;
                StringBuilder acc = new StringBuilder();
                try {
                    JSONObject data = new JSONObject();
                    data.put("cookie", cookie);
                    data.put("content", content);
                    data.put("mode", "fast".equals(mode) ? "fast" : "thinking");
                    data.put("search", search);
                    if (regenerate) data.put("regen", true);
                    if (session != null && session.remoteId != null && session.remoteId.length() > 0) {
                        data.put("conversation_id", session.remoteId);
                    }
                    if (system != null && system.trim().length() > 0) {
                        String s = system.trim();
                        if (s.length() > 4000) s = s.substring(0, 4000);
                        data.put("system", s);
                    }
                    if (attachmentNames != null && !attachmentNames.isEmpty()) {
                        JSONArray arr = new JSONArray();
                        for (int i = 0; i < attachmentNames.size(); i++) {
                            JSONObject a = new JSONObject();
                            String name = attachmentNames.get(i);
                            a.put("type", isImageName(name) ? "image" : "file");
                            a.put("name", name);
                            arr.put(a);
                        }
                        data.put("attachments", arr);
                    }

                    ws = new WsClient();
                    ws.connect(HOST, PORT, PATH, 20000, 150000);
                    req.bindSocket(ws.socketRef());
                    ws.sendText(envelope("chat", data).toString());

                    while (!req.isCancelled()) {
                        String raw = ws.readText();
                        JSONObject o = new JSONObject(raw);
                        String t = o.optString("type", "");
                        JSONObject d = o.optJSONObject("data");
                        if (d == null) d = new JSONObject();

                        if ("chat.search".equals(t)) {
                            JSONArray results = d.optJSONArray("results");
                            int n = results == null ? 0 : results.length();
                            if (searchAware != null) searchAware.onSearch(n, d.optString("error", ""));
                        } else if ("chat.start".equals(t)) {
                            String conv = d.optString("conversation_id", "");
                            if (session != null && conv.length() > 0) {
                                session.remoteId = conv;
                                SessionStore.save(app, session);
                            }
                            cb.onStart();
                        } else if ("chat.reasoning".equals(t)) {
                            cb.onDelta("", d.optString("content", ""));
                        } else if ("chat.delta".equals(t)) {
                            String piece = d.optString("content", "");
                            acc.append(piece);
                            cb.onDelta(piece, "");
                        } else if ("chat.done".equals(t)) {
                            finished = true;
                            if (acc.length() == 0) {
                                String whole = d.optString("content", "");
                                if (whole.length() > 0) cb.onDelta(whole, "");
                            }
                            if (session != null) {
                                String title = d.optString("title", "");
                                if (title.length() > 0) session.title = title;
                                String conv = d.optString("conversation_id", "");
                                if (conv.length() > 0) session.remoteId = conv;
                                SessionStore.save(app, session);
                            }
                            cb.onDone(false);
                            return;
                        } else if ("chat.error".equals(t)) {
                            finished = true;
                            cb.onError(humanize(d.optString("message", "模型调用失败")), raw, false);
                            return;
                        } else if ("error".equals(t)) {
                            finished = true;
                            if ("auth".equals(d.optString("code", ""))) TcpAuth.clear(app);
                            cb.onError(humanize(d.optString("message", "请求失败")), raw, false);
                            return;
                        }
                    }
                    if (req.isCancelled()) {
                        finished = true;
                        cb.onDone(true);
                    }
                } catch (Throwable e) {
                    if (finished) return;
                    if (req.isCancelled()) {
                        cb.onDone(true);
                        return;
                    }
                    if (e instanceof java.net.SocketTimeoutException) {
                        cb.onError("等待回复超时", "timeout", false);
                    } else {
                        cb.onError(describe(e), stack(e), false);
                    }
                } finally {
                    if (ws != null) ws.close();
                }
            }
        });
        return req;
    }

    // ---------------------------------------------------------------- 健康检查

    public static void health(final HealthListener listener) {
        RequestQueue.get().submit(new Runnable() {
            public void run() {
                long t0 = System.currentTimeMillis();
                HttpURLConnection conn = null;
                try {
                    URL url = new URL(HEALTH_URL);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(6000);
                    conn.setRequestMethod("GET");
                    int code = conn.getResponseCode();
                    BufferedReader r = new BufferedReader(new InputStreamReader(
                            code >= 400 ? conn.getErrorStream() : conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null && sb.length() < 2048) sb.append(line);
                    r.close();
                    boolean ok = code == 200 && sb.toString().indexOf("\"ok\":true") >= 0;
                    listener.onResult(ok, ok ? "服务正常（HTTP 200）" : "HTTP " + code,
                            System.currentTimeMillis() - t0);
                } catch (Throwable e) {
                    listener.onResult(false, describe(e), System.currentTimeMillis() - t0);
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        });
    }

    // ---------------------------------------------------------------- 同步落盘

    private static void applyConversation(Context ctx, JSONObject d) {
        JSONObject conv = d.optJSONObject("conversation");
        if (conv == null) return;
        String rid = conv.optString("id", "");
        if (rid.length() == 0) return;
        JSONArray msgs = d.optJSONArray("messages");

        ArrayList<Session> all = SessionStore.list(ctx);
        Session target = null;
        for (int i = 0; i < all.size(); i++) {
            if (rid.equals(all.get(i).remoteId)) {
                target = SessionStore.load(ctx, all.get(i).id);
                break;
            }
        }
        if (target == null) {
            target = new Session();
            target.id = "r_" + safe(rid);
            target.remoteId = rid;
        }
        target.title = conv.optString("title", "云端会话");
        long created = conv.optLong("created_at", 0);
        long updated = conv.optLong("updated_at", 0);
        target.createdAt = created > 0 ? created * 1000L : System.currentTimeMillis();
        target.updatedAt = updated > 0 ? updated * 1000L : target.createdAt;
        target.messages.clear();

        if (msgs != null) {
            for (int i = 0; i < msgs.length(); i++) {
                JSONObject mo = msgs.optJSONObject(i);
                if (mo == null) continue;
                String role = mo.optString("role", "user");
                String content = mo.optString("content", "");
                String reasoning = mo.optString("reasoning", "");
                if (content.length() == 0 && reasoning.length() == 0) continue;
                Message m = new Message("assistant".equals(role) ? Message.ROLE_ASSISTANT : Message.ROLE_USER,
                        content);
                m.reasoning = reasoning == null ? "" : reasoning;
                String meta = mo.optString("meta", "");
                if (meta.length() > 2 && meta.charAt(0) == '{') {
                    try {
                        org.json.JSONArray sr = new org.json.JSONObject(meta).optJSONArray("search");
                        if (sr != null) m.searchCount = sr.length();
                    } catch (Exception ignored) {
                    }
                }
                long at = mo.optLong("created_at", 0);
                if (at > 0) m.time = at * 1000L;
                target.messages.add(m);
            }
        }
        if (target.messages.isEmpty()) target.autoTitle();
        SessionStore.save(ctx, target);
    }

    private static String safe(String id) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < id.length() && sb.length() < 40; i++) {
            char c = id.charAt(i);
            if ((c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || c == '-' || c == '_') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        return sb.length() == 0 ? "cloud" : sb.toString();
    }

    private static boolean isImageName(String path) {
        if (path == null) return false;
        String p = path.toLowerCase();
        return p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png")
                || p.endsWith(".webp") || p.endsWith(".gif") || p.endsWith(".bmp");
    }

    private static JSONObject envelope(String type, JSONObject data) throws Exception {
        JSONObject o = new JSONObject();
        o.put("v", 1);
        o.put("id", nextId());
        o.put("type", type);
        o.put("data", data);
        return o;
    }

    private static String humanize(String msg) {
        if (msg == null) return "请求失败";
        if (msg.indexOf("1305") >= 0 || msg.indexOf("429") >= 0) {
            return "模型当前访问量过大，请稍后重试";
        }
        if (msg.indexOf("401") >= 0) return "登录已失效，请重新登录";
        return msg;
    }

    private static String describe(Throwable e) {
        if (e == null) return "未知错误";
        String m = e.getMessage();
        if (m == null || m.length() == 0) m = e.getClass().getSimpleName();
        return m;
    }

    private static String stack(Throwable e) {
        if (e == null) return "";
        return e.getClass().getSimpleName() + ": " + describe(e);
    }
}
