package org.telegram.jamgram;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/**
 * Builds a mock chat: who the other person is, and every message with its side, text, date and time.
 * Mock chats stay on this device (see {@link MockChats}).
 */
public class MockChatEditorActivity extends BaseFragment {

    private static final int DONE = 1;
    private static final SimpleDateFormat DATE = new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault());

    private MockChats.Chat draft;
    private EditText firstName;
    private EditText lastName;
    private CheckBox online;
    private LinearLayout messageList;

    /** userId 0 starts a new mock chat. */
    public static MockChatEditorActivity of(long userId) {
        Bundle args = new Bundle();
        args.putLong("user_id", userId);
        return new MockChatEditorActivity(args);
    }

    public MockChatEditorActivity(Bundle args) {
        super(args);
    }

    @Override
    public boolean onFragmentCreate() {
        long userId = getArguments() == null ? 0 : getArguments().getLong("user_id");
        draft = userId != 0 ? MockChats.get(userId) : null;
        if (draft == null) {
            draft = new MockChats.Chat();
        }
        return super.onFragmentCreate();
    }

    private int color(int key) {
        return Theme.getColor(key, getResourceProvider());
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(draft.userId == 0 ? "New mock chat" : "Edit mock chat");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == DONE) {
                    save();
                }
            }
        });
        actionBar.createMenu().addItem(DONE, R.drawable.ic_ab_done);

        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(color(Theme.key_windowBackgroundGray));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(note(context, "Mock chats are only on this phone. They are never sent to the server and nobody else can see them."));

        LinearLayout person = section(context, root, "Other person");
        firstName = input(context, "First name", draft.firstName);
        person.addView(firstName);
        lastName = input(context, "Last name (optional)", draft.lastName);
        person.addView(lastName);
        online = checkbox(context, "Show as online", draft.online);
        person.addView(online);

        LinearLayout messages = section(context, root, "Messages");
        messageList = new LinearLayout(context);
        messageList.setOrientation(LinearLayout.VERTICAL);
        messages.addView(messageList);
        Button add = button(context, "Add message", color(Theme.key_featuredStickers_addButton), color(Theme.key_featuredStickers_buttonText));
        add.setOnClickListener(v -> editMessage(null));
        messages.addView(add, buttonParams());

        if (draft.userId != 0) {
            Button delete = button(context, "Delete mock chat", color(Theme.key_text_RedRegular), 0xffffffff);
            delete.setOnClickListener(v -> confirmDelete());
            LinearLayout danger = section(context, root, null);
            danger.addView(delete, buttonParams());
        }

        renderMessages();
        fragmentView = scroll;
        return fragmentView;
    }

    // ---- building blocks ----

    private TextView note(Context context, String text) {
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        t.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText));
        t.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(14), AndroidUtilities.dp(21), AndroidUtilities.dp(6));
        return t;
    }

    private LinearLayout section(Context context, LinearLayout root, String title) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(color(Theme.key_windowBackgroundWhite));
        box.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(title == null ? 8 : 14), AndroidUtilities.dp(21), AndroidUtilities.dp(10));
        if (title != null) {
            TextView header = new TextView(context);
            header.setText(title);
            header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            header.setTypeface(AndroidUtilities.bold());
            header.setTextColor(color(Theme.key_windowBackgroundWhiteBlueHeader));
            box.addView(header);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = AndroidUtilities.dp(12);
        root.addView(box, lp);
        return box;
    }

    private EditText input(Context context, String hint, String value) {
        EditText e = new EditText(context);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        e.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
        e.setHintTextColor(color(Theme.key_windowBackgroundWhiteHintText));
        e.setBackgroundTintList(ColorStateList.valueOf(color(Theme.key_windowBackgroundWhiteInputField)));
        return e;
    }

    private CheckBox checkbox(Context context, String label, boolean checked) {
        CheckBox c = new CheckBox(context);
        c.setText(label);
        c.setChecked(checked);
        c.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        c.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
        c.setButtonTintList(ColorStateList.valueOf(color(Theme.key_checkbox)));
        return c;
    }

    private Button button(Context context, String label, int background, int textColor) {
        Button b = new Button(context);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        b.setTypeface(AndroidUtilities.bold());
        b.setTextColor(textColor);
        b.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(8), background, Theme.multAlpha(background, 0.8f)));
        return b;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(44));
        lp.topMargin = AndroidUtilities.dp(10);
        return lp;
    }

    // ---- messages ----

    private void sortDraft() {
        Collections.sort(draft.messages, Comparator.comparingInt(m -> m.date));
    }

    private void renderMessages() {
        messageList.removeAllViews();
        Context context = getContext();
        if (draft.messages.isEmpty()) {
            messageList.addView(note(context, "No messages yet. Add the first one."));
            return;
        }
        String name = TextUtils.isEmpty(firstName.getText()) ? "Them" : firstName.getText().toString().trim();
        for (MockChats.Message m : draft.messages) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, AndroidUtilities.dp(10), 0, AndroidUtilities.dp(10));
            row.setBackground(Theme.getSelectorDrawable(false));
            TextView meta = new TextView(context);
            String ticks = m.out ? (m.read ? "  ✓✓" : "  ✓") : "";
            meta.setText((m.out ? "You" : name) + " · " + DATE.format(new Date(m.date * 1000L)) + ticks + (m.edited ? " · edited" : ""));
            meta.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            meta.setTextColor(color(m.out ? Theme.key_windowBackgroundWhiteBlueText4 : Theme.key_windowBackgroundWhiteGrayText));
            TextView text = new TextView(context);
            text.setText(m.text);
            text.setMaxLines(3);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            text.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
            row.addView(meta);
            row.addView(text);
            row.setOnClickListener(v -> editMessage(m));
            messageList.addView(row);
        }
    }

    /** Adds a message (m == null) or edits one in the draft. */
    private void editMessage(MockChats.Message existing) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        final MockChats.Message m = existing != null ? existing.copy() : new MockChats.Message();
        if (existing == null) {
            MockChats.Message last = draft.top();
            m.date = last != null ? last.date + 60 : (int) (System.currentTimeMillis() / 1000);
            m.out = last != null && !last.out; // alternate sides by default
        }

        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(4), AndroidUtilities.dp(24), 0);

        RadioGroup side = new RadioGroup(context);
        side.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton them = radio(context, "From them");
        RadioButton me = radio(context, "From me");
        side.addView(them);
        side.addView(me);
        (m.out ? me : them).setChecked(true);
        form.addView(side);

        EditText text = input(context, "Message", m.text);
        text.setSingleLine(false);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMaxLines(6);
        form.addView(text);

        final Calendar when = Calendar.getInstance();
        when.setTimeInMillis(m.date * 1000L);
        LinearLayout dateRow = new LinearLayout(context);
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        Button dateButton = button(context, "", color(Theme.key_windowBackgroundGray), color(Theme.key_windowBackgroundWhiteBlackText));
        Button timeButton = button(context, "", color(Theme.key_windowBackgroundGray), color(Theme.key_windowBackgroundWhiteBlackText));
        Runnable showWhen = () -> {
            dateButton.setText(new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(when.getTime()));
            timeButton.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(when.getTime()));
        };
        showWhen.run();
        dateButton.setOnClickListener(v -> new DatePickerDialog(context, (picker, y, mo, d) -> {
            when.set(y, mo, d);
            showWhen.run();
        }, when.get(Calendar.YEAR), when.get(Calendar.MONTH), when.get(Calendar.DAY_OF_MONTH)).show());
        timeButton.setOnClickListener(v -> new TimePickerDialog(context, (picker, h, min) -> {
            when.set(Calendar.HOUR_OF_DAY, h);
            when.set(Calendar.MINUTE, min);
            when.set(Calendar.SECOND, 0);
            showWhen.run();
        }, when.get(Calendar.HOUR_OF_DAY), when.get(Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(context)).show());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(40), 1f);
        half.topMargin = AndroidUtilities.dp(8);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, AndroidUtilities.dp(40), 1f);
        half2.topMargin = AndroidUtilities.dp(8);
        half2.leftMargin = AndroidUtilities.dp(8);
        dateRow.addView(dateButton, half);
        dateRow.addView(timeButton, half2);
        form.addView(dateRow);

        CheckBox read = checkbox(context, "Read by them (two ticks)", m.read);
        CheckBox edited = checkbox(context, "Show as edited", m.edited);
        form.addView(read);
        form.addView(edited);
        read.setVisibility(m.out ? View.VISIBLE : View.GONE);
        side.setOnCheckedChangeListener((group, checkedId) -> read.setVisibility(checkedId == me.getId() ? View.VISIBLE : View.GONE));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(existing == null ? "Add message" : "Edit message");
        builder.setView(form);
        builder.setPositiveButton(existing == null ? "Add" : "Save", (dialog, which) -> {
            String body = text.getText().toString();
            if (body.trim().isEmpty()) {
                Toast.makeText(context, "A message needs text", Toast.LENGTH_SHORT).show();
                return;
            }
            m.text = body;
            m.out = me.isChecked();
            m.read = read.isChecked();
            m.edited = edited.isChecked();
            m.date = (int) (when.getTimeInMillis() / 1000);
            if (existing != null) {
                draft.messages.set(draft.messages.indexOf(existing), m);
            } else {
                draft.messages.add(m);
            }
            sortDraft();
            renderMessages();
        });
        builder.setNegativeButton("Cancel", null);
        if (existing != null) {
            builder.setNeutralButton("Delete", (dialog, which) -> {
                draft.messages.remove(existing);
                renderMessages();
            });
        }
        showDialog(builder.create());
    }

    private RadioButton radio(Context context, String label) {
        RadioButton r = new RadioButton(context);
        r.setId(View.generateViewId());
        r.setText(label);
        r.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        r.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
        r.setButtonTintList(ColorStateList.valueOf(color(Theme.key_checkbox)));
        r.setPadding(0, 0, AndroidUtilities.dp(16), 0);
        return r;
    }

    // ---- saving ----

    private void save() {
        draft.firstName = firstName.getText().toString().trim();
        draft.lastName = lastName.getText().toString().trim();
        draft.online = online.isChecked();
        if (draft.firstName.isEmpty()) {
            Toast.makeText(getParentActivity(), "Give the other person a name", Toast.LENGTH_SHORT).show();
            return;
        }
        if (draft.messages.isEmpty()) {
            Toast.makeText(getParentActivity(), "Add at least one message", Toast.LENGTH_SHORT).show();
            return;
        }
        MockChats.Chat saved = MockChats.save(draft);
        MockChats.applyToClient(currentAccount, saved.userId);
        // Close any open copy of this chat, then show the saved version in its place.
        if (getParentLayout() != null) {
            for (BaseFragment f : new ArrayList<>(getParentLayout().getFragmentStack())) {
                if (f instanceof ChatActivity && ((ChatActivity) f).getDialogId() == saved.userId) {
                    f.removeSelfFromStack();
                }
            }
        }
        Bundle args = new Bundle();
        args.putLong("user_id", saved.userId);
        presentFragment(new ChatActivity(args), true);
    }

    private void confirmDelete() {
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle("Delete mock chat");
        builder.setMessage("This removes the mock chat and its messages from this phone.");
        builder.setPositiveButton("Delete", (dialog, which) -> {
            long userId = draft.userId;
            MockChats.delete(userId);
            if (getParentLayout() != null) {
                for (BaseFragment f : new ArrayList<>(getParentLayout().getFragmentStack())) {
                    if (f instanceof ChatActivity && ((ChatActivity) f).getDialogId() == userId) {
                        f.removeSelfFromStack();
                    }
                }
            }
            MessagesController.getInstance(currentAccount).deleteDialog(userId, 0);
            finishFragment();
        });
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }
}
