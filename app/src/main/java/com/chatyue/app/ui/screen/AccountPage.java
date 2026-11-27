package com.chatyue.app.ui.screen;

import android.text.InputType;
import android.view.View;

import com.chatyue.app.MainActivity;
import com.chatyue.app.core.Icons;
import com.chatyue.app.core.Palette;
import com.chatyue.app.data.Session;
import com.chatyue.app.data.SessionStore;
import com.chatyue.app.net.RequestQueue;
import com.chatyue.app.net.TcpAuth;
import com.chatyue.app.net.TcpClient;
import com.chatyue.app.ui.widget.FieldBox;
import com.chatyue.app.ui.widget.Label;
import com.chatyue.app.ui.widget.SoftButton;
import com.chatyue.app.util.TimeUtil;

import java.util.ArrayList;

/**
 * 3.1 账号中心：注册 / 登录 / 云端会话同步 / 退出 / 连接诊断。
 *
 * 页面在 Login 与已登录两种形态间切换；所有网络回调都回到主线程再动 UI，
 * 避免 Android 1.5–4.x 上「在后台线程改 View」导致的 WindowManager 崩溃。
 */
public class AccountPage extends BasePage {

    private FieldBox userBox;
    private FieldBox passBox;
    private FieldBox nickBox;
    private SoftButton loginBtn;
    private SoftButton regBtn;
    private boolean busy;

    public AccountPage(MainActivity a) {
        super(a, "账号", "ChatYUE TCP · 30 天免登录");
        build();
    }

    @Override
    public void onPageShown() {
        build();
    }

    private void build() {
        resetContent();
        if (TcpAuth.isLoggedIn(act)) buildLoggedIn();
        else buildLogin();
    }

    // ------------------------------------------------------------ 已登录

    private void buildLoggedIn() {
        heading("已登录", "云端会话、联网搜索与思考模式都由账号生效");

        section("账号");
        newCard(0);
        row(Icons.USER, "用户名", TcpAuth.username(act), null);
        row(Icons.SPARKLE, "昵称", TcpAuth.nickname(act), null);
        final String cookie = TcpAuth.cookie(act);
        String masked = cookie.length() > 12
                ? cookie.substring(0, 6) + "…" + cookie.substring(cookie.length() - 4)
                : "••••••";
        row(Icons.LOCK, "登录凭证", masked, null);
        row(Icons.CLOCK, "登录时间", TimeUtil.friendly(TcpAuth.loginAt(act)), null);

        section("云端");
        newCard(0);
        ArrayList<Session> all = SessionStore.list(act);
        int cloud = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).remoteId != null && all.get(i).remoteId.length() > 0) cloud++;
        }
        rowWithValue(Icons.DOC, "已同步会话", cloud + " / " + all.size(), null);

        primaryButton("同步云端会话", new View.OnClickListener() {
            public void onClick(View v) {
                doSync();
            }
        });

        ghostButton("连接诊断", new View.OnClickListener() {
            public void onClick(View v) {
                doHealth();
            }
        });

        ghostButton("退出登录", new View.OnClickListener() {
            public void onClick(View v) {
                doLogout();
            }
        });

        note("退出只删除本机 Cookie，云端会话仍保留；再次登录会自动同步回来。");
        note("图片不会上传到服务器，也不会进入云同步；需要识图时请用文字描述。");
    }

    // ------------------------------------------------------------ 未登录

    private void buildLogin() {
        heading("登录 ChatYUE", "账号密码注册后可直接登录，登录时同步之前的对话");

        section("账号密码");
        userBox = field("用户名", "3-32 位，支持中英文、数字、_ . -", "", 1);
        passBox = field("密码", "6-64 位", "", 1);
        passBox.edit.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        nickBox = field("昵称（注册时可填）", "例如：初眠", "", 1);

        loginBtn = primaryButton("登录", new View.OnClickListener() {
            public void onClick(View v) {
                doAuth(false);
            }
        });
        regBtn = ghostButton("注册并登录", new View.OnClickListener() {
            public void onClick(View v) {
                doAuth(true);
            }
        });

        ghostButton("连接诊断", new View.OnClickListener() {
            public void onClick(View v) {
                doHealth();
            }
        });

        section("说明");
        newCard(0);
        row(Icons.GLOBE, "Bing 联网搜索", "登录后可在对话页开启，只检索 Bing", null);
        row(Icons.WAIT, "思考 / 快速", "思考模型更细，快速模型更省时", null);
        row(Icons.DOC, "历史同步", "登录后自动拉取云端会话与最近 200 条消息", null);
        row(Icons.IMAGE, "图片不保存", "只回显数量，不参与识图", null);
        note("账号与密码只用于这一次握手；本机只保存服务端下发的 Cookie。");
    }

    // ------------------------------------------------------------ 行为

    private void doAuth(final boolean register) {
        if (busy) return;
        String u = userBox == null ? "" : userBox.text();
        String p = passBox == null ? "" : passBox.text();
        if (u.length() < 3 || u.length() > 32) {
            act.toast("用户名需 3-32 位");
            return;
        }
        if (p.length() < 6 || p.length() > 64) {
            act.toast("密码需 6-64 位");
            return;
        }
        String nick = nickBox == null ? "" : nickBox.text();
        busy = true;
        setBusy(true, register ? "正在注册…" : "正在登录…");
        TcpClient.login(act, u, p, register, nick, new TcpClient.AuthListener() {
            public void onAuth(String cookie, String username, String nickname, long userId, boolean isNew) {
                uiToast(isNew ? "注册成功，已登录" : "登录成功");
            }

            public void onProgress(final int conversations, final int messages) {
                runOnUi(new Runnable() {
                    public void run() {
                        act.toast("正在同步：" + conversations + " 个会话 / " + messages + " 条消息");
                    }
                });
            }

            public void onDone(final int conversations, final int messages) {
                busy = false;
                runOnUi(new Runnable() {
                    public void run() {
                        build();
                        act.toast("已同步 " + conversations + " 个会话、" + messages + " 条消息");
                    }
                });
            }

            public void onError(final String message) {
                busy = false;
                runOnUi(new Runnable() {
                    public void run() {
                        setBusy(false, null);
                        act.toast(message);
                    }
                });
            }
        });
    }

    private void doSync() {
        if (busy) return;
        busy = true;
        setBusy(true, "正在同步云端会话…");
        TcpClient.sync(act, new TcpClient.AuthListener() {
            public void onAuth(String cookie, String username, String nickname, long userId, boolean isNew) {
            }

            public void onProgress(int conversations, int messages) {
            }

            public void onDone(final int conversations, final int messages) {
                busy = false;
                runOnUi(new Runnable() {
                    public void run() {
                        build();
                        act.toast("同步完成：" + conversations + " 个会话 / " + messages + " 条消息");
                    }
                });
            }

            public void onError(final String message) {
                busy = false;
                runOnUi(new Runnable() {
                    public void run() {
                        setBusy(false, null);
                        act.toast(message);
                    }
                });
            }
        });
    }

    private void doLogout() {
        if (busy) return;
        busy = true;
        TcpClient.logout(act, new TcpClient.SimpleListener() {
            public void onDone() {
                busy = false;
                runOnUi(new Runnable() {
                    public void run() {
                        build();
                        act.toast("已退出登录");
                    }
                });
            }

            public void onError(final String message) {
                busy = false;
                runOnUi(new Runnable() {
                    public void run() {
                        build();
                        act.toast(message);
                    }
                });
            }
        });
    }

    private void doHealth() {
        act.toast("正在检测 24512/chatyue…");
        TcpClient.health(new TcpClient.HealthListener() {
            public void onResult(final boolean ok, final String message, final long costMs) {
                runOnUi(new Runnable() {
                    public void run() {
                        act.toast((ok ? "连接正常 · " : "连接失败 · ") + message + " · " + costMs + "ms");
                    }
                });
            }
        });
    }

    private void setBusy(boolean on, final String label) {
        if (loginBtn != null) {
            loginBtn.setText(on ? label : "登录");
            loginBtn.setEnabled(!on);
        }
        if (regBtn != null) regBtn.setEnabled(!on);
    }

    private void uiToast(final String msg) {
        runOnUi(new Runnable() {
            public void run() {
                act.toast(msg);
            }
        });
    }

    private void runOnUi(Runnable r) {
        RequestQueue.get().postMain(r);
    }
}
