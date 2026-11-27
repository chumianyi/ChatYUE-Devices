package com.chatyue.app.ui;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.chatyue.app.MainActivity;
import com.chatyue.app.core.Icons;
import com.chatyue.app.core.Palette;
import com.chatyue.app.core.Ui;
import com.chatyue.app.data.Session;
import com.chatyue.app.data.SessionStore;
import com.chatyue.app.ui.overlay.Dialog;
import com.chatyue.app.ui.screen.AccountPage;
import com.chatyue.app.ui.screen.SearchPage;
import com.chatyue.app.ui.widget.BounceScrollView;
import com.chatyue.app.ui.widget.IconButton;
import com.chatyue.app.ui.widget.Label;
import com.chatyue.app.ui.widget.RoundBox;
import com.chatyue.app.ui.widget.SessionRow;
import com.chatyue.app.ui.widget.SoftButton;

import java.util.ArrayList;

/**
 * 平板左栏：不是手机首页的缩放版，而是「常驻工作区导航」。
 * 会话、账号、设置都在这里切换，右侧只负责详情，所以详情页不需要返回按钮。
 */
public class TabletRailPage extends Page {

    private LinearLayout container;
    private BounceScrollView scroll;
    private String selectedId = "";
    private int count;

    public TabletRailPage(MainActivity a) {
        super(a);
        setBackgroundColor(Palette.BG);
        buildShell();
        refresh();
    }

    private void buildShell() {
        LinearLayout main = new LinearLayout(act);
        main.setOrientation(LinearLayout.VERTICAL);
        addView(main, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        FrameLayout top = new FrameLayout(act);
        main.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, Ui.dp(66)));

        Label logo = new Label(act, "ChatYUE", 22f, Palette.INK, true);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.CENTER_VERTICAL);
        llp.leftMargin = Ui.dp(18);
        top.addView(logo, llp);

        Label tag = new Label(act, "平板工作区", 10.5f, Palette.INK_3, false);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.CENTER_VERTICAL);
        tlp.leftMargin = Ui.dp(108);
        top.addView(tag, tlp);

        IconButton search = new IconButton(act, Icons.SEARCH, Palette.CARD, Palette.INK_2, 36, 17);
        search.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openTabletDetail(new SearchPage(act));
            }
        });
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(Ui.dp(36), Ui.dp(36),
                Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        slp.rightMargin = Ui.dp(14);
        top.addView(search, slp);

        scroll = new BounceScrollView(act);
        container = new LinearLayout(act);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(Ui.dp(14), 0, Ui.dp(14), Ui.dp(142));
        scroll.addView(container, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        main.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        main.addView(buildFooter(), footerParams());
    }

    private LinearLayout.LayoutParams footerParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, Ui.dp(116));
        lp.leftMargin = Ui.dp(12);
        lp.rightMargin = Ui.dp(12);
        lp.bottomMargin = Ui.dp(12);
        return lp;
    }

    private View buildFooter() {
        RoundBox box = new RoundBox(act);
        box.setFill(Palette.CARD);
        box.setRadius(24);
        box.setShadow(Palette.SHADOW, 10);
        box.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(10));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        box.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        SoftButton newChat = new SoftButton(act, "＋  新对话", 13.5f, 0xFFFFFFFF, Palette.PINK);
        newChat.bold(true).radius(18);
        newChat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openNewChat();
            }
        });
        col.addView(newChat, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, Ui.dp(48)));

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, Ui.dp(42));
        rlp.topMargin = Ui.dp(8);
        col.addView(row, rlp);

        SoftButton account = new SoftButton(act, "账号", 12f, Palette.INK_2, Palette.BG_DEEP);
        account.radius(15);
        account.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openTabletDetail(new AccountPage(act));
            }
        });
        row.addView(account, new LinearLayout.LayoutParams(0, Ui.dp(42), 1f));

        SoftButton settings = new SoftButton(act, "设置", 12f, Palette.INK_2, Palette.BG_DEEP);
        settings.radius(15);
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openSettings();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
        sp.leftMargin = Ui.dp(8);
        row.addView(settings, sp);
        return box;
    }

    public void setSelected(String id) {
        selectedId = id == null ? "" : id;
        refresh();
    }

    @Override
    public void onPageShown() {
        refresh();
    }

    @Override
    public void onDataChanged() {
        refresh();
    }

    public void refresh() {
        if (container == null) return;
        container.removeAllViews();
        ArrayList<Session> all = SessionStore.list(act);
        count = all.size();

        if (!com.chatyue.app.net.TcpAuth.isLoggedIn(act)) {
            RoundBox banner = new RoundBox(act);
            banner.setFill(Palette.PINK_TINT);
            banner.setRadius(16);
            banner.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
            Label text = new Label(act, "未登录 · 点击登录后同步云端会话", 10.5f, Palette.PINK_DEEP, false);
            banner.addView(text, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            banner.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    act.openTabletDetail(new AccountPage(act));
                }
            });
            container.addView(banner, lp(0, 0, 0, 10));
        }

        Label head = new Label(act, "最近会话", 12f, Palette.INK_2, true);
        container.addView(head, lp(2, 6, 2, 8));

        if (all.isEmpty()) {
            Label empty = new Label(act, "还没有会话，点下方新建一个。", 12f, Palette.INK_3, false);
            container.addView(empty, lp(2, 8, 2, 12));
        } else {
            for (int i = 0; i < all.size(); i++) {
                final Session s = all.get(i);
                SessionRow row = new SessionRow(act, s, s.id.equals(selectedId), i == all.size() - 1);
                row.setListener(new SessionRow.Listener() {
                    public void onClick(Session session) {
                        act.openChat(session);
                    }

                    public void onDelete(final Session session) {
                        Dialog.confirm(act.root().overlay, "删除会话", "本地和云端都会删除，确定吗？", "删除", new Runnable() {
                            public void run() {
                                SessionStore.delete(act, session.id);
                                refresh();
                            }
                        });
                    }

                    public void onLongClick(Session session) {
                        Dialog.input(act.root().overlay, "重命名会话", "输入新的标题", session.title,
                                new Dialog.InputCallback() {
                                    public void onInput(String text) {
                                        if (text == null || text.trim().length() == 0) return;
                                        session.title = text.trim();
                                        SessionStore.save(act, session);
                                        refresh();
                                    }
                                });
                    }
                });
                container.addView(row, lp(0, 0, 0, 6));
            }
        }

        Label foot = new Label(act, count + " 个会话 · 左栏常驻", 10f, Palette.INK_4, false);
        container.addView(foot, lp(2, 10, 2, 0));
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.leftMargin = Ui.dp(l);
        p.topMargin = Ui.dp(t);
        p.rightMargin = Ui.dp(r);
        p.bottomMargin = Ui.dp(b);
        return p;
    }
}
