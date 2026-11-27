package com.chatyue.app.net;

import android.content.Context;

import com.chatyue.app.data.Prefs;

/**
 * ChatYUE TCP 账号状态（Cookie + 用户资料）。
 *
 * Cookie 由服务端下发，48 位十六进制、30 天有效；客户端只保存令牌，
 * 不保存密码。退出登录会同时删本地 Cookie 并通知服务端注销。
 */
public final class TcpAuth {

    private static final String K_COOKIE = "tcp_cookie";
    private static final String K_USER = "tcp_user";
    private static final String K_NICK = "tcp_nick";
    private static final String K_UID = "tcp_uid";
    private static final String K_LOGIN_AT = "tcp_login_at";
    private static final String K_SEARCH = "tcp_search";
    private static final String K_MODE = "tcp_mode";

    private TcpAuth() {
    }

    public static String cookie(Context c) {
        return Prefs.getString(c, K_COOKIE, "");
    }

    public static void setCookie(Context c, String v) {
        Prefs.setString(c, K_COOKIE, v == null ? "" : v);
        if (v != null && v.length() > 0) {
            Prefs.setLong(c, K_LOGIN_AT, System.currentTimeMillis());
        }
    }

    public static boolean isLoggedIn(Context c) {
        return cookie(c).length() > 0;
    }

    public static String username(Context c) {
        return Prefs.getString(c, K_USER, "");
    }

    public static String nickname(Context c) {
        String n = Prefs.getString(c, K_NICK, "");
        return n.length() > 0 ? n : username(c);
    }

    public static long userId(Context c) {
        return Prefs.getLong(c, K_UID, 0);
    }

    public static long loginAt(Context c) {
        return Prefs.getLong(c, K_LOGIN_AT, 0);
    }

    public static void saveUser(Context c, String username, String nickname, long id) {
        Prefs.setString(c, K_USER, username == null ? "" : username);
        Prefs.setString(c, K_NICK, nickname == null ? "" : nickname);
        Prefs.setLong(c, K_UID, id);
    }

    public static void clear(Context c) {
        Prefs.setString(c, K_COOKIE, "");
        Prefs.setString(c, K_USER, "");
        Prefs.setString(c, K_NICK, "");
        Prefs.setLong(c, K_UID, 0);
        Prefs.setLong(c, K_LOGIN_AT, 0);
    }

    /** 联网搜索：默认关闭，只在 TCP 通道生效。 */
    public static boolean search(Context c) {
        return Prefs.getBool(c, K_SEARCH, false);
    }

    public static void setSearch(Context c, boolean v) {
        Prefs.setBool(c, K_SEARCH, v);
    }

    /** thinking / fast。 */
    public static String mode(Context c) {
        return "fast".equals(Prefs.getString(c, K_MODE, "thinking")) ? "fast" : "thinking";
    }

    public static void setMode(Context c, String v) {
        Prefs.setString(c, K_MODE, "fast".equals(v) ? "fast" : "thinking");
    }

    public static String modeLabel(Context c) {
        return "fast".equals(mode(c)) ? "快速" : "思考";
    }
}
