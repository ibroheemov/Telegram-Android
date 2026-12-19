package org.telegram.jamgram;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

/**
 * The admin's account management, opened from the admin account's own menu: create, rename, disable and sign out
 * accounts, write messages between demo accounts, and read the activity log. The server checks every request.
 */
public class AdminActivity extends BaseFragment {

    private interface Call {
        JsonObject run() throws JamgramApi.ApiException;
    }

    private LinearLayout list;
    private EditText search;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(getString(R.string.JamgramAdminTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        LinearLayout root = column(context);
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(action(context, getString(R.string.JamgramAdminCreate), this::createAccount));

        root.addView(header(context, getString(R.string.JamgramAdminDemoSection)));
        root.addView(note(context, getString(R.string.JamgramAdminDemoInfo)));
        root.addView(action(context, getString(R.string.JamgramAdminNewMessage), () -> withDemoAccounts(this::writeDemoMessage)));
        root.addView(action(context, getString(R.string.JamgramAdminNewGroup), () -> withDemoAccounts(this::createDemoGroup)));
        root.addView(action(context, getString(R.string.JamgramAdminActivity), this::showActivity));

        root.addView(header(context, getString(R.string.JamgramAdminAccounts)));
        search = input(context, getString(R.string.JamgramAdminSearch), "");
        search.setOnEditorActionListener((v, actionId, event) -> {
            load();
            return true;
        });
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        root.addView(search);
        list = column(context);
        list.setPadding(0, 0, 0, 0);
        root.addView(list);

        fragmentView = scroll;
        load();
        return fragmentView;
    }

    // ---- accounts ----

    private void load() {
        String path = "/v1/admin/users?q=" + android.net.Uri.encode(search.getText().toString().trim());
        request(() -> JamgramApi.get(path, true), res -> {
            list.removeAllViews();
            JsonArray users = res.getAsJsonArray("users");
            if (users.size() == 0) {
                list.addView(note(list.getContext(), getString(R.string.JamgramAdminNoAccounts)));
            }
            for (int i = 0; i < users.size(); i++) {
                list.addView(row(list.getContext(), users.get(i).getAsJsonObject()));
            }
        });
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static boolean flag(JsonObject o, String key) {
        return o.has(key) && o.get(key).getAsBoolean();
    }

    private static String name(JsonObject user) {
        String name = (text(user, "first_name") + " " + text(user, "last_name")).trim();
        return name.isEmpty() ? text(user, "email") : name;
    }

    private View row(Context context, JsonObject user) {
        StringBuilder title = new StringBuilder(name(user));
        if ("admin".equals(text(user, "role"))) {
            title.append(" · ").append(getString(R.string.JamgramAdminTagAdmin));
        }
        if (flag(user, "demo")) {
            title.append(" · ").append(getString(R.string.JamgramAdminTagDemo));
        }
        if (flag(user, "disabled")) {
            title.append(" · ").append(getString(R.string.JamgramAdminTagDisabled));
        }
        String login = text(user, "login");
        TextView row = new TextView(context);
        row.setText(title + "\n" + (login.isEmpty() ? text(user, "email") : login));
        row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        row.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        row.setPadding(0, AndroidUtilities.dp(10), 0, AndroidUtilities.dp(10));
        row.setBackground(Theme.getSelectorDrawable(false));
        row.setOnClickListener(v -> accountMenu(user));
        return row;
    }

    private void accountMenu(JsonObject user) {
        String path = "/v1/admin/users/" + user.get("id").getAsLong();
        List<CharSequence> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        items.add(getString(R.string.JamgramAdminEditName));
        actions.add(() -> editName(user, path));
        if (!"admin".equals(text(user, "role"))) {
            if (!text(user, "login").isEmpty()) {
                items.add(getString(R.string.JamgramAdminResetPassword));
                actions.add(() -> confirm(getString(R.string.JamgramAdminResetPassword), formatString(R.string.JamgramAdminResetConfirm, name(user)),
                        () -> post(path + "/reset-password", res -> showPassword(text(user, "login"), text(res, "temporary_password")))));
            }
            items.add(getString(R.string.JamgramAdminSignOut));
            actions.add(() -> post(path + "/sign-out", res -> toast(getString(R.string.JamgramAdminDone))));
            if (flag(user, "disabled")) {
                items.add(getString(R.string.JamgramAdminEnable));
                actions.add(() -> post(path + "/enable", res -> load()));
            } else {
                items.add(getString(R.string.JamgramAdminDisable));
                actions.add(() -> confirm(getString(R.string.JamgramAdminDisable), formatString(R.string.JamgramAdminDisableConfirm, name(user)),
                        () -> post(path + "/disable", res -> load())));
            }
        }
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(name(user))
                .setItems(items.toArray(new CharSequence[0]), (d, which) -> AndroidUtilities.runOnUIThread(actions.get(which), 200))
                .create());
    }

    private void createAccount() {
        Context context = getParentActivity();
        LinearLayout form = column(context);
        EditText login = input(context, getString(R.string.JamgramAdminUsername), "");
        login.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText first = input(context, getString(R.string.JamgramAdminFirstName), "");
        EditText last = input(context, getString(R.string.JamgramAdminLastName), "");
        CheckBox demo = new CheckBox(context);
        demo.setText(getString(R.string.JamgramAdminDemo));
        demo.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        form.addView(login);
        form.addView(first);
        form.addView(last);
        form.addView(demo);
        form(getString(R.string.JamgramAdminCreate), form, getString(R.string.JamgramAdminSave), () -> {
            JsonObject body = new JsonObject();
            body.addProperty("login", login.getText().toString().trim());
            body.addProperty("first_name", first.getText().toString().trim());
            body.addProperty("last_name", last.getText().toString().trim());
            body.addProperty("demo", demo.isChecked());
            request(() -> JamgramApi.post("/v1/admin/users", body, true), res -> {
                load();
                showPassword(text(res.getAsJsonObject("user"), "login"), text(res, "temporary_password"));
            });
        });
    }

    private void editName(JsonObject user, String path) {
        Context context = getParentActivity();
        LinearLayout form = column(context);
        EditText first = input(context, getString(R.string.JamgramAdminFirstName), text(user, "first_name"));
        EditText last = input(context, getString(R.string.JamgramAdminLastName), text(user, "last_name"));
        form.addView(first);
        form.addView(last);
        form(getString(R.string.JamgramAdminEditName), form, getString(R.string.JamgramAdminSave), () -> {
            JsonObject body = new JsonObject();
            body.addProperty("first_name", first.getText().toString().trim());
            body.addProperty("last_name", last.getText().toString().trim());
            request(() -> JamgramApi.patch(path, body, true), res -> load());
        });
    }

    private void showPassword(String login, String password) {
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(formatString(R.string.JamgramAdminPassword, login))
                .setMessage(formatString(R.string.JamgramAdminPasswordOnce, password))
                .setPositiveButton(getString(R.string.JamgramAdminCopy), (d, w) -> AndroidUtilities.addToClipboard(password))
                .setNegativeButton(getString(R.string.JamgramAdminOK), null)
                .create());
    }

    // ---- demo messages ----

    /** Loads the demo accounts and groups, then opens a form that needs them. */
    private void withDemoAccounts(java.util.function.BiConsumer<List<JsonObject>, JsonArray> then) {
        request(() -> {
            JsonObject res = JamgramApi.get("/v1/admin/users", true);
            res.add("groups", JamgramApi.get("/v1/admin/demo/groups", true).get("groups"));
            return res;
        }, res -> {
            List<JsonObject> demos = new ArrayList<>();
            for (com.google.gson.JsonElement e : res.getAsJsonArray("users")) {
                if (flag(e.getAsJsonObject(), "demo") && !flag(e.getAsJsonObject(), "disabled")) {
                    demos.add(e.getAsJsonObject());
                }
            }
            if (demos.size() < 2) {
                toast(getString(R.string.JamgramAdminNeedDemo));
                return;
            }
            then.accept(demos, res.getAsJsonArray("groups"));
        });
    }

    private void createDemoGroup(List<JsonObject> demos, JsonArray groups) {
        Context context = getParentActivity();
        LinearLayout form = column(context);
        EditText title = input(context, getString(R.string.JamgramAdminGroupName), "");
        form.addView(title);
        List<CheckBox> boxes = new ArrayList<>();
        for (JsonObject user : demos) {
            CheckBox box = new CheckBox(context);
            box.setText(name(user));
            box.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            boxes.add(box);
            form.addView(box);
        }
        form(getString(R.string.JamgramAdminNewGroup), form, getString(R.string.JamgramAdminSave), () -> {
            JsonArray members = new JsonArray();
            long creator = 0;
            for (int i = 0; i < boxes.size(); i++) {
                if (!boxes.get(i).isChecked()) {
                    continue;
                }
                long id = demos.get(i).get("id").getAsLong();
                if (creator == 0) {
                    creator = id;
                } else {
                    members.add(id);
                }
            }
            JsonObject body = new JsonObject();
            body.addProperty("title", title.getText().toString().trim());
            body.addProperty("creator_id", creator);
            body.add("user_ids", members);
            request(() -> JamgramApi.post("/v1/admin/demo/groups", body, true), res -> toast(getString(R.string.JamgramAdminDone)));
        });
    }

    private void writeDemoMessage(List<JsonObject> demos, JsonArray groups) {
        Context context = getParentActivity();
        LinearLayout form = column(context);
        List<String> senders = new ArrayList<>();
        List<String> targets = new ArrayList<>();
        List<JsonObject> peers = new ArrayList<>();
        for (JsonObject user : demos) {
            senders.add(name(user));
            targets.add(name(user));
            peers.add(peer("user", user.get("id").getAsLong()));
        }
        for (com.google.gson.JsonElement e : groups) {
            targets.add(formatString(R.string.JamgramAdminGroup, text(e.getAsJsonObject(), "title")));
            peers.add(peer("chat", e.getAsJsonObject().get("id").getAsLong()));
        }
        form.addView(note(context, getString(R.string.JamgramAdminFrom)));
        Spinner from = spinner(context, senders);
        form.addView(from);
        form.addView(note(context, getString(R.string.JamgramAdminTo)));
        Spinner to = spinner(context, targets);
        to.setSelection(1);
        form.addView(to);
        EditText message = input(context, getString(R.string.JamgramAdminMessage), "");
        message.setSingleLine(false);
        form.addView(message);

        long[] date = {0};
        TextView when = note(context, formatString(R.string.JamgramAdminDate, getString(R.string.JamgramAdminNow)));
        when.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        when.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            DatePickerDialog dialog = new DatePickerDialog(context, (picker, year, month, day) ->
                    new TimePickerDialog(context, (p, hour, minute) -> {
                        c.set(year, month, day, hour, minute, 0);
                        date[0] = c.getTimeInMillis() / 1000;
                        when.setText(formatString(R.string.JamgramAdminDate, new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(new Date(date[0] * 1000))));
                    }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                    c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
            dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
            dialog.show();
        });
        form.addView(when);

        form(getString(R.string.JamgramAdminNewMessage), form, getString(R.string.JamgramAdminSend), () -> {
            JsonObject body = new JsonObject();
            body.addProperty("from_id", demos.get(from.getSelectedItemPosition()).get("id").getAsLong());
            body.add("to", peers.get(to.getSelectedItemPosition()));
            body.addProperty("text", message.getText().toString());
            body.addProperty("date", date[0]);
            request(() -> JamgramApi.post("/v1/admin/demo/messages", body, true), res -> toast(getString(R.string.JamgramAdminSent)));
        });
    }

    private static JsonObject peer(String type, long id) {
        JsonObject peer = new JsonObject();
        peer.addProperty("type", type);
        peer.addProperty("id", id);
        return peer;
    }

    // ---- activity log ----

    private void showActivity() {
        request(() -> JamgramApi.get("/v1/admin/audit", true), res -> {
            SimpleDateFormat time = new SimpleDateFormat("d MMM, HH:mm", Locale.getDefault());
            StringBuilder log = new StringBuilder();
            for (com.google.gson.JsonElement e : res.getAsJsonArray("entries")) {
                JsonObject entry = e.getAsJsonObject();
                log.append(time.format(new Date(entry.get("date").getAsLong() * 1000))).append("  ")
                        .append(text(entry, "action")).append("  #").append(entry.get("target_id").getAsLong()).append('\n');
            }
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(getString(R.string.JamgramAdminActivity))
                    .setMessage(log.length() == 0 ? getString(R.string.JamgramAdminNoActivity) : log.toString())
                    .setPositiveButton(getString(R.string.JamgramAdminOK), null)
                    .create());
        });
    }

    // ---- requests ----

    private void request(Call call, Utilities.Callback<JsonObject> done) {
        Utilities.globalQueue.postRunnable(() -> {
            try {
                JsonObject res = call.run();
                AndroidUtilities.runOnUIThread(() -> {
                    if (!isFinishing() && getParentActivity() != null) {
                        done.run(res);
                    }
                });
            } catch (JamgramApi.ApiException e) {
                // The server's messages say what was wrong with the input; other failures get a general line.
                String message = e.status >= 400 && e.status < 500 ? e.getMessage() : getString(R.string.JamgramAdminError);
                AndroidUtilities.runOnUIThread(() -> {
                    if (!isFinishing() && getParentActivity() != null) {
                        toast(message);
                    }
                });
            }
        });
    }

    private void post(String path, Utilities.Callback<JsonObject> done) {
        request(() -> JamgramApi.post(path, null, true), done);
    }

    // ---- building blocks ----

    private void toast(String message) {
        Toast.makeText(getParentActivity(), message, Toast.LENGTH_LONG).show();
    }

    private void confirm(String title, String message, Runnable yes) {
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(getString(R.string.JamgramAdminOK), (d, w) -> yes.run())
                .setNegativeButton(getString(R.string.JamgramAdminCancel), null)
                .create());
    }

    private void form(String title, View content, String positive, Runnable submit) {
        ScrollView scroll = new ScrollView(getParentActivity());
        scroll.addView(content);
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(positive, (d, w) -> submit.run())
                .setNegativeButton(getString(R.string.JamgramAdminCancel), null)
                .create());
    }

    private static LinearLayout column(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(8), AndroidUtilities.dp(21), AndroidUtilities.dp(8));
        return box;
    }

    private static TextView note(Context context, String value) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        t.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        t.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(4));
        return t;
    }

    private static TextView header(Context context, String value) {
        TextView t = note(context, value);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader));
        t.setPadding(0, AndroidUtilities.dp(18), 0, 0);
        return t;
    }

    private static TextView action(Context context, String label, Runnable run) {
        TextView t = new TextView(context);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        t.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4));
        t.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12));
        t.setBackground(Theme.getSelectorDrawable(false));
        t.setOnClickListener(v -> run.run());
        return t;
    }

    private static EditText input(Context context, String hint, String value) {
        EditText e = new EditText(context);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        e.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        e.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        return e;
    }

    private static Spinner spinner(Context context, List<String> labels) {
        Spinner spinner = new Spinner(context);
        spinner.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, labels));
        return spinner;
    }
}
