package com.chatyue.app.ui;

import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.chatyue.app.MainActivity;
import com.chatyue.app.core.Palette;
import com.chatyue.app.core.Ui;
import com.chatyue.app.ui.screen.AccountPage;
import com.chatyue.app.ui.widget.Label;
import com.chatyue.app.ui.widget.RoundBox;
import com.chatyue.app.ui.widget.SoftButton;

/** 平板右侧的空白态：不显示返回按钮，所有入口都在左侧常驻栏。 */
public class TabletWelcomePage extends Page {

    public TabletWelcomePage(MainActivity a) {
        super(a);
        setBackgroundColor(Palette.BG);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(44), Ui.dp(44), Ui.dp(44), Ui.dp(44));
        addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT));

        TextView eyebrow = new TextView(a);
        eyebrow.setText("CHATYUE · TABLET");
        eyebrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        eyebrow.setTextColor(Palette.PINK_DEEP);
        col.addView(eyebrow, lp(0, 8, 0, 0));

        TextView title = new TextView(a);
        title.setText("左边保留主页，右边专心对话。");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setTextColor(Palette.INK);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setLineSpacing(Ui.dpf(3), 1f);
        col.addView(title, lp(0, 10, 0, 0));

        TextView sub = new TextView(a);
        sub.setText("选择会话、账号或设置时，左栏一直留在原位，只替换右侧详情。页面之间只留 10dp 小间距，并且不显示返回按钮。");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        sub.setTextColor(Palette.INK_2);
        sub.setLineSpacing(Ui.dpf(5), 1f);
        col.addView(sub, lp(0, 12, 0, 0));

        RoundBox card = new RoundBox(a);
        card.setFill(Palette.CARD);
        card.setRadius(24);
        card.setShadow(Palette.SHADOW, 12);
        card.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(20));

        LinearLayout cardCol = new LinearLayout(a);
        cardCol.setOrientation(LinearLayout.VERTICAL);
        card.addView(cardCol, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        Label tip = new Label(a, "从这里开始", 13f, Palette.INK, true);
        cardCol.addView(tip, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, Ui.dp(24)));

        SoftButton newChat = new SoftButton(a, "新建一个对话", 14f, 0xFFFFFFFF, Palette.PINK);
        newChat.bold(true).radius(18);
        newChat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openNewChat();
            }
        });
        cardCol.addView(newChat, lp(0, 12, 0, 0));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        cardCol.addView(row, lp(0, 10, 0, 0));

        SoftButton account = new SoftButton(a, "账号", 12f, Palette.INK_2, Palette.BG_DEEP);
        account.radius(15);
        account.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openTabletDetail(new AccountPage(act));
            }
        });
        row.addView(account, new LinearLayout.LayoutParams(0, Ui.dp(42), 1f));

        SoftButton settings = new SoftButton(a, "设置", 12f, Palette.INK_2, Palette.BG_DEEP);
        settings.radius(15);
        settings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                act.openSettings();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
        sp.leftMargin = Ui.dp(8);
        row.addView(settings, sp);

        col.addView(card, lp(0, 26, 0, 0));

        View spacer = new View(a);
        col.addView(spacer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        Label footer = new Label(a, "TCP · 103.236.99.177:24512/chatyue", 10.5f, Palette.INK_4, false);
        col.addView(footer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, Ui.dp(20)));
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
