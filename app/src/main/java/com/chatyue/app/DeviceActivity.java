package com.chatyue.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.StateSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.chatyue.app.data.Message;
import com.chatyue.app.data.Prefs;
import com.chatyue.app.data.Session;
import com.chatyue.app.data.SessionStore;
import com.chatyue.app.net.ChatClient;
import com.chatyue.app.net.Request;
import com.chatyue.app.net.TcpAuth;
import com.chatyue.app.net.TcpClient;
import com.chatyue.app.util.TimeUtil;

import java.util.ArrayList;

/**
 * 电视端 / 手表端共用的简洁界面。
 *
 * 不复用手机的 Canvas 页面，而是使用系统原生控件：电视可以拿到 D-pad 焦点，
 * 手表可以拿到小屏与系统输入法；两者共用同一套 TCP 登录、同步和流式对话。
 */
public class DeviceActivity extends Activity {

    private static final int BG = 0xFF0F1115;
    private static final int CARD = 0xFF1B1E24;
    private static final int CARD_2 = 0xFF252A33;
    private static final int INK = 0xFFF1F3F7;
    private static final int SUB = 0xFFA3ABBA;
    private static final int MUTED = 0xFF727C8D;
    private static final int ACCENT = 0xFFB69CFF;
    private static final int USER = 0xFF3A3150;
    private static final int BOT = 0xFF20242C;
    private static final int LINE = 0xFF303641;

    private static final int SCREEN_LOGIN = 0;
    private static final int SCREEN_HOME = 1;
    private static final int SCREEN_CHAT = 2;
    private static final int SCREEN_SETTINGS = 3;

    private FrameLayout content;
    private int screen = SCREEN_LOGIN;
    private boolean wear;
    private int pad;
    private float titleSize;
    private float bodySize;
    private float smallSize;

    private Session session;
    private Message assistant;
    private Request streamRequest;
    private boolean streaming;

    private LinearLayout messagesBox;
    private ScrollView messageScroll;
    private EditText input;
    private Button sendButton;
    private Button stopButton;
    private TextView statusView;
    private Button firstFocus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));

        wear = DeviceConfig.isWear();
        pad = UiDp(wear ? 10 : 42);
        titleSize = wear ? 19f : 32f;
        bodySize = wear ? 12.5f : 18f;
        smallSize = wear ? 10.5f : 13f;

        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(BG);
        content = new FrameLayout(this);
        shell.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
        setContentView(shell);

        if (TcpAuth.isLoggedIn(this)) {
            showHome();
            syncSessions(false);
        } else {
            showLogin();
        }
    }

    private int UiDp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int UiDp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onBackPressed() {
        if (screen == SCREEN_CHAT || screen == SCREEN_SETTINGS) {
            showHome();
            return;
        }
        super.onBackPressed();
    }

    // ---------------------------------------------------------------- 基础样式

    private GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(UiDp(radius));
        if (stroke != 0) g.setStroke(UiDp(1), stroke);
        return g;
    }

    private Drawable focusBox(int fill, int radius) {
        StateListDrawable list = new StateListDrawable();
        GradientDrawable focused = box(ACCENT, 0, radius);
        GradientDrawable normal = box(fill, LINE, radius);
        list.addState(new int[]{android.R.attr.state_focused}, focused);
        list.addState(StateSet.WILD_CARD, normal);
        return list;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value == null ? "" : value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setLineSpacing(UiDp(3), 1f);
        return t;
    }

    private Button action(String value, boolean primary) {
        Button b = new Button(this);
        b.setText(value);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, wear ? 12f : 16f);
        b.setTextColor(primary ? 0xFF16131F : INK);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setMinHeight(UiDp(wear ? 38 : 52));
        b.setPadding(UiDp(12), 0, UiDp(12), 0);
        b.setBackgroundDrawable(primary ? box(ACCENT, 0, 14)
                : focusBox(CARD_2, 14));
        b.setFocusable(true);
        return b;
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, wear ? 12f : 16f);
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        e.setPadding(UiDp(14), UiDp(10), UiDp(14), UiDp(10));
        e.setBackgroundDrawable(box(CARD_2, LINE, 14));
        e.setFocusable(true);
        e.setFocusableInTouchMode(true);
        return e;
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);
        return col;
    }

    private ScrollView scrollColumn(LinearLayout col) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        return s;
    }

    private void setScreen(View v) {
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));
    }

    private LinearLayout header(String title, String subtitle, boolean back) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (back) {
            Button b = action("‹ 返回", false);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    showHome();
                }
            });
            row.addView(b, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, UiDp(wear ? 38 : 48)));
        }
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(UiDp(back ? 12 : 0), 0, 0, 0);
        TextView t = text(title, titleSize, INK, true);
        titles.addView(t, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (subtitle != null && subtitle.length() > 0) {
            TextView s = text(subtitle, smallSize, SUB, false);
            s.setPadding(0, UiDp(4), 0, 0);
            titles.addView(s, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        row.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- 登录

    private void showLogin() {
        screen = SCREEN_LOGIN;
        LinearLayout col = column();
        col.addView(text("ChatYUE", wear ? 22f : 38f, INK, true),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView sub = text(wear ? "手表端 · 登录后同步云端会话" : "电视端 · 登录后同步云端会话",
                wear ? 10.5f : 14f, SUB, false);
        sub.setPadding(0, UiDp(6), 0, UiDp(wear ? 12 : 20));
        col.addView(sub);
        col.addView(text("服务器 " + TcpClient.HOST + ":" + TcpClient.PORT, smallSize, MUTED, false));

        final EditText user = field("账号 / 用户名", InputType.TYPE_CLASS_TEXT);
        final EditText pass = field("密码（6–64 位）", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final CheckBox register = new CheckBox(this);
        register.setText("注册新账号");
        register.setTextColor(SUB);
        register.setTextSize(TypedValue.COMPLEX_UNIT_SP, smallSize);

        LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, UiDp(wear ? 42 : 52));
        fieldLp.topMargin = UiDp(10);
        col.addView(user, fieldLp);
        LinearLayout.LayoutParams field2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, UiDp(wear ? 42 : 52));
        field2.topMargin = UiDp(8);
        col.addView(pass, field2);
        col.addView(register, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, UiDp(34)));

        final Button go = action("登录", true);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String u = user.getText().toString().trim();
                String p = pass.getText().toString();
                if (u.length() < 3 || u.length() > 32) {
                    toast("用户名需 3–32 位");
                    return;
                }
                if (p.length() < 6 || p.length() > 64) {
                    toast("密码需 6–64 位");
                    return;
                }
                doLogin(u, p, register.isChecked(), go);
            }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, UiDp(wear ? 40 : 52));
        glp.topMargin = UiDp(8);
        col.addView(go, glp);

        TextView hint = text("注册后账号密码也可直接登录；登录成功会同步之前的对话。", smallSize, MUTED, false);
        hint.setPadding(0, UiDp(10), 0, 0);
        col.addView(hint);

        firstFocus = go;
        setScreen(scrollColumn(col));
        go.requestFocus();
    }

    private void doLogin(final String username, final String password, final boolean register, final Button button) {
        button.setEnabled(false);
        button.setText(register ? "注册中…" : "登录中…");
        TcpClient.login(this, username, password, register, register ? username : "", new TcpClient.AuthListener() {
            public void onAuth(String cookie, String name, final String nickname, long userId, boolean isNew) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        button.setText("同步中…");
                    }
                });
            }

            public void onProgress(final int conversations, final int messages) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        button.setText("同步 " + conversations + " 个会话…");
                    }
                });
            }

            public void onDone(final int conversations, final int messages) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        button.setEnabled(true);
                        toast((register ? "注册成功" : "登录成功") + " · " + conversations + " 个会话");
                        showHome();
                    }
                });
            }

            public void onError(final String message) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        button.setEnabled(true);
                        button.setText(register ? "注册" : "登录");
                        toast(message);
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------- 首页

    private void showHome() {
        screen = SCREEN_HOME;
        session = null;
        LinearLayout col = column();
        LinearLayout top = header("ChatYUE", TcpAuth.isLoggedIn(this)
                ? "已登录 · " + TcpAuth.nickname(this) + " · 30 天免登录"
                : "未登录 · 先登录后同步云端会话", false);
        col.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(wear ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        Button newChat = action("＋ 新对话", true);
        newChat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Session s = SessionStore.create(DeviceActivity.this);
                showChat(s);
            }
        });
        actions.addView(newChat, new LinearLayout.LayoutParams(
                wear ? LinearLayout.LayoutParams.FILL_PARENT : 0,
                UiDp(wear ? 38 : 48), wear ? 0 : 1f));
        Button account = action(TcpAuth.isLoggedIn(this) ? "账号" : "登录", false);
        account.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (TcpAuth.isLoggedIn(DeviceActivity.this)) showSettings();
                else showLogin();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                wear ? LinearLayout.LayoutParams.FILL_PARENT : 0,
                UiDp(wear ? 38 : 48), wear ? 0 : 1f);
        if (!wear) alp.leftMargin = UiDp(10); else alp.topMargin = UiDp(8);
        actions.addView(account, alp);
        Button settings = action("设置", false);
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showSettings();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                wear ? LinearLayout.LayoutParams.FILL_PARENT : 0,
                UiDp(wear ? 38 : 48), wear ? 0 : 1f);
        if (!wear) slp.leftMargin = UiDp(10); else slp.topMargin = UiDp(8);
        actions.addView(settings, slp);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        al.topMargin = UiDp(16);
        col.addView(actions, al);

        if (TcpAuth.isLoggedIn(this)) {
            Button sync = action("同步云端会话", false);
            sync.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    syncSessions(true);
                }
            });
            LinearLayout.LayoutParams syn = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.FILL_PARENT, UiDp(wear ? 36 : 46));
            syn.topMargin = UiDp(8);
            col.addView(sync, syn);
        }

        TextView recent = text("最近会话", wear ? 12f : 15f, SUB, true);
        recent.setPadding(0, UiDp(18), 0, UiDp(8));
        col.addView(recent);

        ArrayList<Session> all = SessionStore.list(this);
        if (all.isEmpty()) {
            col.addView(text("还没有会话，点「新对话」开始。", bodySize, MUTED, false));
        } else {
            for (int i = 0; i < all.size() && i < 40; i++) {
                col.addView(sessionCard(all.get(i)), sessionLp());
            }
        }

        firstFocus = newChat;
        setScreen(scrollColumn(col));
        newChat.requestFocus();
    }

    private LinearLayout.LayoutParams sessionLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = UiDp(7);
        return p;
    }

    private View sessionCard(final Session s) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(UiDp(14), UiDp(11), UiDp(14), UiDp(11));
        card.setBackgroundDrawable(focusBox(CARD, 14));
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showChat(s);
            }
        });
        TextView title = text(s.title, wear ? 13f : 17f, INK, true);
        card.addView(title);
        TextView preview = text(s.preview(), wear ? 10.5f : 12.5f, SUB, false);
        preview.setPadding(0, UiDp(4), 0, 0);
        preview.setSingleLine(true);
        card.addView(preview);
        TextView time = text(TimeUtil.friendly(s.updatedAt), wear ? 9f : 10.5f, MUTED, false);
        time.setPadding(0, UiDp(4), 0, 0);
        card.addView(time);
        return card;
    }

    private void syncSessions(final boolean notify) {
        if (!TcpAuth.isLoggedIn(this)) {
            if (notify) showLogin();
            return;
        }
        TcpClient.sync(this, new TcpClient.AuthListener() {
            public void onAuth(String cookie, String username, String nickname, long userId, boolean isNew) {
            }

            public void onProgress(final int conversations, final int messages) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (statusView != null) statusView.setText("同步 " + conversations + " 个会话…");
                    }
                });
            }

            public void onDone(final int conversations, final int messages) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (notify) toast("同步完成 · " + conversations + " 个会话");
                        if (screen == SCREEN_HOME) showHome();
                    }
                });
            }

            public void onError(final String message) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (notify) toast(message);
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------- 聊天

    private void showChat(Session s) {
        screen = SCREEN_CHAT;
        session = s == null ? SessionStore.create(this) : s;
        streaming = false;
        assistant = null;
        streamRequest = null;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, UiDp(wear ? 8 : 18), pad, UiDp(wear ? 6 : 12));

        LinearLayout top = header(session.title, TcpAuth.modeLabel(this) + " · "
                + (TcpAuth.search(this) ? "Bing 开" : "Bing 关"), true);
        root.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout toggles = new LinearLayout(this);
        toggles.setOrientation(LinearLayout.HORIZONTAL);
        Button mode = action("模式：" + TcpAuth.modeLabel(this), false);
        mode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TcpAuth.setMode(DeviceActivity.this, "fast".equals(TcpAuth.mode(DeviceActivity.this)) ? "thinking" : "fast");
                showChat(session);
            }
        });
        toggles.addView(mode, new LinearLayout.LayoutParams(0, UiDp(wear ? 32 : 42), 1f));
        Button bing = action("Bing：" + (TcpAuth.search(this) ? "开" : "关"), false);
        bing.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TcpAuth.setSearch(DeviceActivity.this, !TcpAuth.search(DeviceActivity.this));
                showChat(session);
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, UiDp(wear ? 32 : 42), 1f);
        blp.leftMargin = UiDp(8);
        toggles.addView(bing, blp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = UiDp(8);
        root.addView(toggles, tlp);

        messageScroll = new ScrollView(this);
        messageScroll.setFillViewport(true);
        messagesBox = new LinearLayout(this);
        messagesBox.setOrientation(LinearLayout.VERTICAL);
        messagesBox.setPadding(0, UiDp(8), 0, UiDp(8));
        messageScroll.addView(messagesBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(messageScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        statusView = text("", smallSize, MUTED, false);
        root.addView(statusView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        input = field(wear ? "输入…" : "输入消息，回车发送", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setSingleLine(false);
        input.setMaxLines(3);
        input.setMinHeight(UiDp(wear ? 38 : 48));
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                        && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                    send();
                    return true;
                }
                return false;
            }
        });
        inputRow.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        sendButton = action("发送", true);
        sendButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                send();
            }
        });
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                UiDp(wear ? 56 : 86), UiDp(wear ? 38 : 48));
        sendLp.leftMargin = UiDp(8);
        inputRow.addView(sendButton, sendLp);

        stopButton = action("停止", false);
        stopButton.setVisibility(View.GONE);
        stopButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stop();
            }
        });
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(
                UiDp(wear ? 56 : 86), UiDp(wear ? 38 : 48));
        stopLp.leftMargin = UiDp(8);
        inputRow.addView(stopButton, stopLp);

        root.addView(inputRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        firstFocus = sendButton;
        setScreen(root);
        renderMessages();
        if (!wear) sendButton.requestFocus();
    }

    private void renderMessages() {
        if (messagesBox == null || session == null) return;
        messagesBox.removeAllViews();
        for (int i = 0; i < session.messages.size(); i++) {
            Message m = session.messages.get(i);
            TextView bubble = new TextView(this);
            String t = m.text == null ? "" : m.text;
            if (t.length() == 0 && m.streaming) t = "正在思考…";
            if (t.length() == 0) t = m.error ? "请求失败" : "（空回复）";
            bubble.setText(t);
            bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, bodySize);
            bubble.setTextColor(INK);
            bubble.setPadding(UiDp(13), UiDp(10), UiDp(13), UiDp(10));
            bubble.setLineSpacing(UiDp(3), 1f);
            bubble.setBackgroundDrawable(box(m.isUser() ? USER : BOT, m.error ? 0xFF5A2A2A : 0, 13));
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.HORIZONTAL);
            wrap.setGravity(m.isUser() ? Gravity.RIGHT : Gravity.LEFT);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.topMargin = UiDp(6);
            wrap.addView(bubble, blp);
            messagesBox.addView(wrap, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        if (messageScroll != null) {
            messageScroll.post(new Runnable() {
                public void run() {
                    messageScroll.fullScroll(View.FOCUS_DOWN);
                }
            });
        }
    }

    private void setStreaming(final boolean on) {
        streaming = on;
        if (sendButton != null) sendButton.setEnabled(!on);
        if (stopButton != null) stopButton.setVisibility(on ? View.VISIBLE : View.GONE);
        if (statusView != null) statusView.setText(on ? "正在生成…" : "");
    }

    private void send() {
        if (streaming) return;
        if (!TcpAuth.isLoggedIn(this)) {
            toast("请先登录 ChatYUE 账号");
            showLogin();
            return;
        }
        String text = input == null ? "" : input.getText().toString().trim();
        if (text.length() == 0) return;
        if (session == null) session = SessionStore.create(this);

        Message user = new Message(Message.ROLE_USER, text);
        session.messages.add(user);
        session.autoTitle();
        assistant = new Message(Message.ROLE_ASSISTANT, "");
        assistant.streaming = true;
        assistant.finished = false;
        session.messages.add(assistant);
        session.updatedAt = System.currentTimeMillis();
        SessionStore.save(this, session);
        input.setText("");
        renderMessages();
        setStreaming(true);

        final Session current = session;
        final Message target = assistant;
        String system = Prefs.getString(this, Prefs.KEY_SYSTEM_PROMPT, "");
        streamRequest = TcpClient.chat(this, current, text, TcpAuth.mode(this),
                TcpAuth.search(this), system, new ArrayList<String>(),
                new ChatClient.Callback() {
                    public void onStart() {
                    }

                    public void onDelta(final String content, final String reasoning) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (assistant != target) return;
                                if (content != null && content.length() > 0) target.text = target.text + content;
                                if (reasoning != null && reasoning.length() > 0) {
                                    target.reasoning = target.reasoning + reasoning;
                                }
                                renderMessages();
                            }
                        });
                    }

                    public void onDone(final boolean stopped) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                target.finished = true;
                                target.streaming = false;
                                target.stopped = stopped;
                                current.updatedAt = System.currentTimeMillis();
                                SessionStore.save(DeviceActivity.this, current);
                                assistant = null;
                                streamRequest = null;
                                setStreaming(false);
                                renderMessages();
                                if (session == current) showChatHeaderOnly();
                            }
                        });
                    }

                    public void onError(final String message, String detail, boolean tlsProblem) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                target.finished = true;
                                target.streaming = false;
                                target.error = true;
                                target.text = target.text + (target.text.length() > 0 ? "\n" : "") + message;
                                current.updatedAt = System.currentTimeMillis();
                                SessionStore.save(DeviceActivity.this, current);
                                assistant = null;
                                streamRequest = null;
                                setStreaming(false);
                                renderMessages();
                            }
                        });
                    }
                }, new ChatClient.SearchAware() {
                    public void onSearch(final int count, final String error) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (count > 0) toast("已参考 " + count + " 条 Bing 结果");
                                else if (error != null && error.length() > 0) toast("Bing：" + error);
                            }
                        });
                    }
                }, false);
    }

    private void showChatHeaderOnly() {
        // 标题可能由服务端自动改写；重画页面会丢失输入焦点，所以留到下次打开时刷新。
    }

    private void stop() {
        if (streamRequest != null) streamRequest.cancel();
        if (assistant != null) {
            assistant.streaming = false;
            assistant.stopped = true;
            assistant.finished = true;
        }
        Session current = session;
        if (current != null) {
            current.updatedAt = System.currentTimeMillis();
            SessionStore.save(this, current);
        }
        streamRequest = null;
        assistant = null;
        setStreaming(false);
        renderMessages();
    }

    // ---------------------------------------------------------------- 设置

    private void showSettings() {
        screen = SCREEN_SETTINGS;
        LinearLayout col = column();
        col.addView(header("设置", "电视 / 手表端", true), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Button mode = action("思考模式：" + TcpAuth.modeLabel(this), false);
        mode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TcpAuth.setMode(DeviceActivity.this, "fast".equals(TcpAuth.mode(DeviceActivity.this)) ? "thinking" : "fast");
                showSettings();
            }
        });
        col.addView(mode, settingLp());

        Button bing = action("Bing 联网：" + (TcpAuth.search(this) ? "开" : "关"), false);
        bing.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                TcpAuth.setSearch(DeviceActivity.this, !TcpAuth.search(DeviceActivity.this));
                showSettings();
            }
        });
        col.addView(bing, settingLp());

        if (TcpAuth.isLoggedIn(this)) {
            Button sync = action("立即同步云端会话", false);
            sync.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    syncSessions(true);
                }
            });
            col.addView(sync, settingLp());

            Button logout = action("退出登录（" + TcpAuth.nickname(this) + "）", false);
            logout.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    TcpClient.logout(DeviceActivity.this, new TcpClient.SimpleListener() {
                        public void onDone() {
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    toast("已退出登录");
                                    showLogin();
                                }
                            });
                        }

                        public void onError(final String message) {
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    toast(message);
                                    showLogin();
                                }
                            });
                        }
                    });
                }
            });
            col.addView(logout, settingLp());
        } else {
            Button login = action("去登录", true);
            login.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    showLogin();
                }
            });
            col.addView(login, settingLp());
        }

        TextView info = text("TCP " + TcpClient.HOST + ":" + TcpClient.PORT + TcpClient.PATH
                + "\n最低支持 " + (wear ? "Wear OS" : "Android TV") + "；图片不上传。", smallSize, MUTED, false);
        info.setPadding(0, UiDp(18), 0, 0);
        col.addView(info);

        setScreen(scrollColumn(col));
    }

    private LinearLayout.LayoutParams settingLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, UiDp(wear ? 40 : 50));
        p.topMargin = UiDp(10);
        return p;
    }
}
