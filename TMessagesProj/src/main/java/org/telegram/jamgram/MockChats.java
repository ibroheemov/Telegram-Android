package org.telegram.jamgram;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Mock chats: conversations built on this device for screenshots, demos and mockups. They live only in a local file,
 * are never sent to the server, and are answered by the shim as if they were ordinary private chats.
 *
 * Mock people get user ids from {@link #USER_BASE} and mock messages ids from {@link #MESSAGE_BASE}, ranges the server
 * never hands out, so they cannot collide with real chats in the client's caches.
 */
public final class MockChats {

    public static final long USER_BASE = 7_000_000_000L;
    private static final long USER_RANGE = 1_000_000_000L;
    public static final int MESSAGE_BASE = 1_500_000_000;

    public static final class Message {
        public int id;
        public boolean out;
        public String text = "";
        public int date;
        /** For your own messages: whether they show as read (two ticks). */
        public boolean read = true;
        public boolean edited;

        public Message copy() {
            Message m = new Message();
            m.id = id;
            m.out = out;
            m.text = text;
            m.date = date;
            m.read = read;
            m.edited = edited;
            return m;
        }
    }

    public static final class Chat {
        public long userId;
        public String firstName = "";
        public String lastName = "";
        public boolean online;
        public ArrayList<Message> messages = new ArrayList<>();

        public Chat copy() {
            Chat c = new Chat();
            c.userId = userId;
            c.firstName = firstName;
            c.lastName = lastName;
            c.online = online;
            for (Message m : messages) {
                c.messages.add(m.copy());
            }
            return c;
        }

        public Message top() {
            return messages.isEmpty() ? null : messages.get(messages.size() - 1);
        }
    }

    private static final class State {
        long nextUser = USER_BASE + 1;
        int nextMessage = MESSAGE_BASE;
        ArrayList<Chat> chats = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().create();
    private static State state;
    private static long stateOwner;

    private MockChats() {
    }

    public static boolean isMockUser(long userId) {
        return userId >= USER_BASE && userId < USER_BASE + USER_RANGE;
    }

    public static boolean isMockMessage(int id) {
        return id >= MESSAGE_BASE;
    }

    // ---- storage ----

    /** One file per signed-in user, so mock chats never show up in another account. */
    private static File file() {
        return new File(ApplicationLoader.getFilesDirFixed(), "jamgram_mock_chats_" + JamgramSession.userId() + ".json");
    }

    private static State state() {
        long owner = JamgramSession.userId();
        if (state == null || stateOwner != owner) {
            stateOwner = owner;
            state = new State();
            File f = file();
            if (f.exists()) {
                try (InputStreamReader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                    State loaded = GSON.fromJson(r, State.class);
                    if (loaded != null && loaded.chats != null) {
                        state = loaded;
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        }
        return state;
    }

    private static void persist() {
        File f = file();
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            GSON.toJson(state, w);
        } catch (Exception e) {
            FileLog.e(e);
            return;
        }
        if (!tmp.renameTo(f)) {
            FileLog.e("could not save mock chats");
        }
    }

    // ---- queries and edits (all copies, so callers never touch the stored state) ----

    public static synchronized List<Chat> all() {
        ArrayList<Chat> out = new ArrayList<>();
        for (Chat c : state().chats) {
            out.add(c.copy());
        }
        return out;
    }

    public static synchronized Chat get(long userId) {
        Chat c = find(userId);
        return c == null ? null : c.copy();
    }

    private static Chat find(long userId) {
        for (Chat c : state().chats) {
            if (c.userId == userId) {
                return c;
            }
        }
        return null;
    }

    /**
     * Saves a chat built in the editor (a new one when userId is 0) and returns it as stored. Messages are kept in date
     * order and get fresh ids, since the client orders a chat by message id.
     */
    public static synchronized Chat save(Chat edited) {
        State s = state();
        Chat stored = edited.userId == 0 ? null : find(edited.userId);
        if (stored == null) {
            stored = new Chat();
            stored.userId = edited.userId != 0 ? edited.userId : s.nextUser++;
            s.chats.add(stored);
        }
        stored.firstName = edited.firstName == null ? "" : edited.firstName.trim();
        stored.lastName = edited.lastName == null ? "" : edited.lastName.trim();
        stored.online = edited.online;
        ArrayList<Message> msgs = new ArrayList<>();
        for (Message m : edited.messages) {
            msgs.add(m.copy());
        }
        Collections.sort(msgs, Comparator.comparingInt(m -> m.date));
        for (Message m : msgs) {
            m.id = s.nextMessage++;
        }
        stored.messages = msgs;
        persist();
        return stored.copy();
    }

    public static synchronized void delete(long userId) {
        Chat c = find(userId);
        if (c != null) {
            state().chats.remove(c);
            persist();
        }
    }

    /** A message typed in the chat itself: yours, sent now. */
    public static synchronized Message addOutgoing(long userId, String text) {
        Chat c = find(userId);
        if (c == null) {
            return null;
        }
        Message m = new Message();
        m.id = state().nextMessage++;
        m.out = true;
        m.text = text == null ? "" : text;
        m.read = false;
        Message top = c.top();
        m.date = Math.max((int) (System.currentTimeMillis() / 1000), top == null ? 0 : top.date);
        c.messages.add(m);
        persist();
        return m.copy();
    }

    /** Removes messages from whichever mock chat holds them; returns how many went. */
    public static synchronized int deleteMessages(List<Integer> ids) {
        int removed = 0;
        for (Chat c : state().chats) {
            for (int i = c.messages.size() - 1; i >= 0; i--) {
                if (ids.contains(c.messages.get(i).id)) {
                    c.messages.remove(i);
                    removed++;
                }
            }
        }
        if (removed > 0) {
            persist();
        }
        return removed;
    }

    public static synchronized void clearHistory(long userId) {
        Chat c = find(userId);
        if (c != null) {
            c.messages.clear();
            persist();
        }
    }

    // ---- the chats in the server's JSON shape, so TlConverter turns them into client objects ----

    public static JsonObject userJson(Chat c) {
        JsonObject u = new JsonObject();
        u.addProperty("id", c.userId);
        u.addProperty("first_name", c.firstName);
        u.addProperty("last_name", c.lastName);
        u.addProperty("username", "");
        u.addProperty("online", c.online);
        Message lastTheirs = null;
        for (Message m : c.messages) {
            if (!m.out) {
                lastTheirs = m;
            }
        }
        u.addProperty("last_seen", lastTheirs != null ? lastTheirs.date : 0);
        return u;
    }

    public static JsonObject messageJson(Chat c, Message m, long selfId) {
        JsonObject j = new JsonObject();
        j.addProperty("id", m.id);
        JsonObject peer = new JsonObject();
        peer.addProperty("type", "user");
        peer.addProperty("id", c.userId);
        j.add("peer", peer);
        j.addProperty("from_id", m.out ? selfId : c.userId);
        j.addProperty("out", m.out);
        j.addProperty("text", m.text);
        j.addProperty("date", m.date);
        if (m.edited) {
            j.addProperty("edited_at", m.date);
        }
        return j;
    }

    public static TLRPC.User user(Chat c, long selfId) {
        return TlConverter.user(userJson(c), selfId);
    }

    /** The chat-list entry: everything they wrote counts as read; yours show read up to the last one marked read. */
    public static TLRPC.TL_dialog dialog(Chat c) {
        TLRPC.TL_dialog d = new TLRPC.TL_dialog();
        TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
        peer.user_id = c.userId;
        d.peer = peer;
        Message top = c.top();
        d.top_message = top == null ? 0 : top.id;
        d.last_message_date = top == null ? 0 : top.date;
        d.read_inbox_max_id = d.top_message;
        for (Message m : c.messages) {
            if (m.out && m.read) {
                d.read_outbox_max_id = m.id;
            }
        }
        d.notify_settings = new TLRPC.TL_peerNotifySettings();
        return d;
    }

    /** All mock chats that have messages, as a dialogs page. */
    public static synchronized TLRPC.TL_messages_dialogs dialogs(long selfId) {
        TLRPC.TL_messages_dialogs out = new TLRPC.TL_messages_dialogs();
        for (Chat c : state().chats) {
            Message top = c.top();
            if (top == null) {
                continue;
            }
            out.dialogs.add(dialog(c));
            out.messages.add(TlConverter.message(messageJson(c, top, selfId), selfId, false));
            out.users.add(user(c, selfId));
        }
        out.count = out.dialogs.size();
        return out;
    }

    /** Shows the stored version of a chat: the client drops its cached copy and reloads it from the shim. */
    public static void applyToClient(int account, long userId) {
        Chat c = get(userId);
        MessagesController mc = MessagesController.getInstance(account);
        MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.deleteDialog(userId, 1);
        if (c == null) {
            return;
        }
        long selfId = JamgramSession.userId();
        TLRPC.User user = user(c, selfId);
        ArrayList<TLRPC.User> users = new ArrayList<>();
        users.add(user);
        mc.putUser(user, false, true);
        storage.putUsersAndChats(users, null, true, true);
        if (c.top() == null) {
            return;
        }
        TLRPC.TL_messages_dialogs page = new TLRPC.TL_messages_dialogs();
        page.dialogs.add(dialog(c));
        page.messages.add(TlConverter.message(messageJson(c, c.top(), selfId), selfId, false));
        page.users.add(user);
        page.count = 1;
        mc.processDialogsUpdate(page, null, false);
    }
}
