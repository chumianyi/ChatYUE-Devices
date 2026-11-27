package com.chatyue.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.chatyue.app.data.Message;
import com.chatyue.app.data.Prefs;
import com.chatyue.app.data.Provider;
import com.chatyue.app.data.Providers;
import com.chatyue.app.data.Session;
import com.chatyue.app.data.SessionStore;
import com.chatyue.app.net.ChatClient;
import com.chatyue.app.net.TcpAuth;
import com.chatyue.app.net.Request;
import com.chatyue.app.net.RequestQueue;

import java.util.ArrayList;

/**
 * Android 1.5 经典模式：整个界面只使用系统 Theme 与原生 TextView/ListView/EditText/Button，
 * 不实例化任何自绘控件，也不读取 Palette。页面会很“原生”，这是刻意的。
 */
public class LegacyActivity extends Activity {

    private Session current;
    private ListView list;
    private ArrayAdapter<String> adapter;
    private EditText input;
    private Button send;
    private TextView title;
    private Request request;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTheme(android.R.style.Theme_Light);
        setTitle("ChatYUE · Android 1.5");
        showHome();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void showHome() {
        current = null;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        title = new TextView(this);
        title.setText("ChatYUE · Android 1.5");
        title.setTextSize(20);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(this);
        hint.setText("系统原生控件 · 无自绘 UI");
        hint.setTextSize(12);
        root.addView(hint);

        ArrayList<Session> sessions = SessionStore.list(this);
        ArrayList<String> rows = new ArrayList<String>();
        for (int i = 0; i < sessions.size(); i++) {
            rows.add(sessions.get(i).title == null || sessions.get(i).title.length() == 0
                    ? "新对话" : sessions.get(i).title);
        }
        final ArrayList<Session> data = sessions;
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, rows);
        list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < data.size()) {
                    Session s = SessionStore.load(LegacyActivity.this, data.get(position).id);
                    if (s != null) showChat(s);
                }
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, 0, 1f));

        Button fresh = new Button(this);
        fresh.setText("新建对话");
        fresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Session s = SessionStore.create(LegacyActivity.this);
                showChat(s);
            }
        });
        root.addView(fresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button exit = new Button(this);
        exit.setText("退出原生主题，回到自绘界面");
        exit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setTheme(LegacyActivity.this, 0);
                Intent i = new Intent(LegacyActivity.this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                finish();
            }
        });
        root.addView(exit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private void showChat(Session s) {
        current = s;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        title = new TextView(this);
        title.setText(s.title == null || s.title.length() == 0 ? "新对话" : s.title);
        title.setTextSize(18);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1,
                new ArrayList<String>());
        list = new ListView(this);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, 0, 1f));
        refreshMessages();

        input = new EditText(this);
        input.setHint("输入消息");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(1);
        root.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.FILL_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        Button back = new Button(this);
        back.setText("返回会话");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showHome();
            }
        });
        bar.addView(back, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        send = new Button(this);
        send.setText("发送");
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sendMessage();
            }
        });
        bar.addView(send, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);
        setContentView(root);
        scrollBottom();
    }

    private void refreshMessages() {
        if (adapter == null || current == null) return;
        adapter.clear();
        for (int i = 0; i < current.messages.size(); i++) {
            Message m = current.messages.get(i);
            String who = m.isUser() ? "你" : "ChatYUE";
            String text = m.text == null ? "" : m.text;
            if (text.length() == 0 && m.streaming) text = "…";
            adapter.add(who + "：\n" + text);
        }
        adapter.notifyDataSetChanged();
        scrollBottom();
    }

    private void scrollBottom() {
        if (list != null && adapter != null) {
            list.setSelection(adapter.getCount() - 1);
        }
    }

    private void sendMessage() {
        if (current == null || input == null) return;
        if (Providers.current(this).isTcp() && !TcpAuth.isLoggedIn(this)) {
            android.widget.Toast.makeText(this, "请先在标准界面登录 ChatYUE 账号",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String text = input.getText().toString().trim();
        if (text.length() == 0) return;
        input.setText("");
        Message user = new Message(Message.ROLE_USER, text);
        current.messages.add(user);
        if (current.title == null || current.title.length() == 0 || "新对话".equals(current.title)) {
            current.title = text.length() > 18 ? text.substring(0, 18) : text;
            title.setText(current.title);
        }
        final Message bot = new Message(Message.ROLE_ASSISTANT, "");
        bot.streaming = true;
        bot.finished = false;
        current.messages.add(bot);
        repaint();

        ArrayList<Message> history = new ArrayList<Message>();
        for (int i = 0; i < current.messages.size() - 1; i++) history.add(current.messages.get(i));
        Provider p = Providers.current(this);
        if (send != null) send.setEnabled(false);
        request = ChatClient.send(this, p, history, "", Prefs.getBool(this, Prefs.KEY_MEMORY, true),
                new ChatClient.Callback() {
                    public void onStart() {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                title.setText(title.getText() + " · 正在回复");
                            }
                        });
                    }

                    public void onDelta(final String content, final String reasoning) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (content != null && content.length() > 0) {
                                    bot.text = bot.text + content;
                                }
                                refreshMessages();
                            }
                        });
                    }

                    public void onDone(final boolean stopped) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                bot.streaming = false;
                                bot.finished = true;
                                if (stopped) bot.stopped = true;
                                SessionStore.save(LegacyActivity.this, current);
                                if (send != null) send.setEnabled(true);
                                refreshMessages();
                            }
                        });
                    }

                    public void onError(final String message, final String detail, final boolean tls) {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                bot.streaming = false;
                                bot.finished = true;
                                bot.error = true;
                                bot.text = message == null ? "请求失败" : message;
                                SessionStore.save(LegacyActivity.this, current);
                                if (send != null) send.setEnabled(true);
                                refreshMessages();
                                new AlertDialog.Builder(LegacyActivity.this)
                                        .setTitle("请求失败")
                                        .setMessage(message + (detail == null ? "" : "\n\n" + detail))
                                        .setPositiveButton("知道了", new DialogInterface.OnClickListener() {
                                            public void onClick(DialogInterface d, int w) {
                                                d.dismiss();
                                            }
                                        }).show();
                            }
                        });
                    }
                });
    }

    private void repaint() {
        SessionStore.save(this, current);
        refreshMessages();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (current != null) {
                showHome();
                return true;
            }
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        if (request != null) request.cancel();
        super.onDestroy();
    }
}
