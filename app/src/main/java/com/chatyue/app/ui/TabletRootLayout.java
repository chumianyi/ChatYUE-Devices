package com.chatyue.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.widget.FrameLayout;

import com.chatyue.app.core.Palette;
import com.chatyue.app.core.Ui;

/**
 * 平板双栏：左侧是常驻的主页导航，右侧是详情页。
 * 两栏之间只留 10dp 小间距，避免传统平板模板那种大面积留白。
 */
public class TabletRootLayout extends RootLayout {

    public final FrameLayout railHost;
    private boolean railVisible;

    public TabletRootLayout(Context c) {
        super(c);
        setBackgroundColor(Palette.BG);
        pageHost.setBackgroundColor(Palette.BG);

        railHost = new FrameLayout(c);
        railHost.setBackgroundColor(Palette.BG);
        // 插在 pageHost 之上、Toast/Overlay 之下，否则整块 pageHost 背景会盖住左栏。
        addView(railHost, 1, new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.FILL_PARENT));
        railHost.setVisibility(GONE);
        setRailVisible(false);
    }

    public void setRailVisible(boolean visible) {
        railVisible = visible;
        railHost.setVisibility(visible ? android.view.View.VISIBLE : android.view.View.GONE);
        updatePaneLayout();
    }

    public boolean isRailVisible() {
        return railVisible;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updatePaneLayout();
    }

    private void updatePaneLayout() {
        int width = getWidth();
        int rail = width <= 0 ? Ui.dp(300) : Math.max(Ui.dp(250), Math.min(Ui.dp(330), width / 3));
        int gap = Ui.dp(10);
        FrameLayout.LayoutParams railLp = new FrameLayout.LayoutParams(rail,
                FrameLayout.LayoutParams.FILL_PARENT);
        railHost.setLayoutParams(railLp);

        FrameLayout.LayoutParams pageLp = (FrameLayout.LayoutParams) pageHost.getLayoutParams();
        if (pageLp == null) pageLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.FILL_PARENT, FrameLayout.LayoutParams.FILL_PARENT);
        pageLp.leftMargin = railVisible ? rail + gap : 0;
        pageLp.rightMargin = 0;
        pageLp.topMargin = 0;
        pageLp.bottomMargin = 0;
        pageHost.setLayoutParams(pageLp);
    }
}
