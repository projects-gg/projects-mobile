package gg.projects.mobile.cloud;

import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.util.List;

import gg.projects.mobile.cloud.auto.AutoFrames;
import gg.projects.mobile.cloud.console.Bars;
import gg.projects.mobile.cloud.inventory.InvFrames;
import gg.projects.mobile.cloud.movement.MoveFrames;
import gg.projects.mobile.social.Json;

/**
 * The live console socket's messages (services/cloud-afk README "Live console socket", "AFK+ live socket") turned
 * into calls, and its close codes into what to do next. Pure, so the socket ({@link CloudLive}) stays thin and the
 * tests read the same frames the service sends.
 */
public final class CloudLiveFrames {
    private CloudLiveFrames() {}

    public interface Listener {
        void hello(boolean hostOnline, List<String> accounts, long leaseSeconds, long now);

        void state(String acct, JsonObject live);

        void console(String acct, List<CloudModel.ConsoleLine> lines, int skipped, boolean snapshot);

        void host(boolean online);

        void error(String code, @Nullable String acct);

        void ai(String acct, JsonObject ai);

        void approval(String acct, CloudModel.Approval approval);

        /** AFK+: new audit log entries ({@code aud}, batches at least 2 s apart). */
        default void audit(String acct, List<PlusModel.AuditEntry> items) {}

        /** AFK+: orders whose progress or live state changed ({@code aiord}; their status is the client's to derive). */
        default void orders(String acct, java.util.Map<String, PlusModel.OrderView> orders) {}

        /** AFK+ (QoL Q1): a message the assistant left to the owner ({@code aimsg}): "Mesajlar" is read again. */
        default void message(String acct, int count, long at) {}

        void bye(@Nullable String reason);

        /** CAFK-FEAT: whether the inventory shows now ({@code invst}). */
        default void invState(String acct, InvFrames.Status status) {}

        /** The player inventory ({@code inv}), whole. */
        default void inventory(String acct, InvFrames.Inv frame) {}

        /** The window the server opened or closed ({@code win}). */
        default void window(String acct, InvFrames.Win frame) {}

        /** PHONE-059: the server's own item pictures the machine names for the account ({@code art}); null for none. */
        default void art(String acct, @Nullable String set) {}

        /** The answer to a move ({@code invres}); {@code error} null: the client sent it to the server. */
        default void invResult(String id, @Nullable InvFrames.Error error) {}

        /** The status strip ({@code bars}). */
        default void bars(String acct, Bars bars) {}

        /** Movement: whether the account can move now and what it is doing ({@code movst}). */
        default void moveState(String acct, MoveFrames.State state) {}

        /** Where it stands ({@code pos}). */
        default void position(String acct, MoveFrames.Pos pos) {}

        /** The answer to a movement operation ({@code movres}); {@code error} null: the account started it. */
        default void moveResult(String id, @Nullable MoveFrames.Error error) {}

        /** Auto-fishing and auto-mining: what the modes do ({@code autost}; a mode it leaves out did not change). */
        default void autoState(String acct, AutoFrames.Update update) {}

        /** The answer to an auto operation ({@code autores}); {@code error} null: the machine did it. */
        default void autoResult(String id, @Nullable AutoFrames.Error error) {}
    }

    /** Hands one message to {@code listener}; false for one it does not know (ignored, the contract's rule). */
    public static boolean dispatch(@Nullable JsonObject message, Listener listener) {
        if (message == null) return false;
        String type = Json.str(message, "t", "");
        String acct = Json.str(message, "acct");
        switch (type) {
            case "hello": {
                JsonObject host = Json.obj(message, "host");
                listener.hello(Json.bool(host, "online", false), Json.strings(message, "accts"), Json.num(message, "leaseSeconds", 600),
                        Json.num(message, "now", 0));
                return true;
            }
            case "st": {
                JsonObject live = Json.obj(message, "live");
                if (acct == null || live == null) return false;
                listener.state(acct, live);
                return true;
            }
            case "con":
                if (acct == null) return false;
                listener.console(acct, CloudModel.ConsoleLine.list(message, "lines"), (int) Json.num(message, "skipped", 0),
                        Json.bool(message, "snapshot", false));
                return true;
            case "host":
                listener.host(Json.bool(message, "online", false));
                return true;
            case "error":
                listener.error(Json.str(message, "code", "bad_request"), acct);
                return true;
            case "aist": {
                JsonObject ai = Json.obj(message, "ai");
                if (acct == null || ai == null) return false;
                listener.ai(acct, ai);
                return true;
            }
            case "aud":
                if (acct == null) return false;
                listener.audit(acct, PlusModel.AuditEntry.list(message, "items"));
                return true;
            case "aiord":
                if (acct == null) return false;
                listener.orders(acct, PlusModel.OrderView.map(Json.obj(message, "orders")));
                return true;
            case "aimsg":
                if (acct == null) return false;
                listener.message(acct, (int) Json.num(message, "count", 0), Json.num(message, "at", 0));
                return true;
            case "aiapproval": {
                CloudModel.Approval approval = CloudModel.Approval.read(Json.obj(message, "approval"));
                if (acct == null || approval == null) return false;
                listener.approval(acct, approval);
                return true;
            }
            case "bye":
                listener.bye(Json.str(message, "reason"));
                return true;
            case "pong":
                return true;
            case "invst":
                if (acct == null) return false;
                listener.invState(acct, InvFrames.Status.read(message));
                return true;
            case "inv":
                if (acct == null) return false;
                listener.inventory(acct, InvFrames.Inv.read(message));
                return true;
            case "win":
                if (acct == null) return false;
                listener.window(acct, InvFrames.Win.read(message));
                return true;
            case "art":
                if (acct == null) return false;
                listener.art(acct, Json.str(message, "set"));
                return true;
            case "invres": {
                String id = Json.str(message, "id");
                if (id == null) return false;
                JsonObject error = Json.obj(message, "error");
                listener.invResult(id, error == null && Json.bool(message, "ok", false) ? null
                        : InvFrames.Error.read(error == null ? new JsonObject() : error));
                return true;
            }
            case "bars":
                if (acct == null) return false;
                listener.bars(acct, Bars.read(message));
                return true;
            case "movst":
                if (acct == null) return false;
                listener.moveState(acct, MoveFrames.State.read(message));
                return true;
            case "pos":
                if (acct == null) return false;
                listener.position(acct, MoveFrames.Pos.read(message));
                return true;
            case "movres": {
                String id = Json.str(message, "id");
                if (id == null) return false;
                JsonObject error = Json.obj(message, "error");
                listener.moveResult(id, error == null && Json.bool(message, "ok", false) ? null
                        : MoveFrames.Error.read(error == null ? new JsonObject() : error));
                return true;
            }
            case "autost":
                if (acct == null) return false;
                listener.autoState(acct, AutoFrames.Update.read(message));
                return true;
            case "autores": {
                String id = Json.str(message, "id");
                if (id == null) return false;
                JsonObject error = Json.obj(message, "error");
                listener.autoResult(id, error == null && Json.bool(message, "ok", false) ? null
                        : AutoFrames.Error.read(error == null ? new JsonObject() : error));
                return true;
            }
            default:
                return false;
        }
    }

    /** What a close code asks for. */
    public enum After {
        /** 4000: replaced by a newer socket of the player: no automatic reconnect ("Burada aç"). */
        REPLACED,
        /** 4001: the session ended: sign in again. */
        SIGNED_OUT,
        /** 4004: the player's accounts on this machine changed: reconnect now. */
        RECONNECT_NOW,
        /** 4008: too many messages: wait a minute. */
        WAIT_A_MINUTE,
        /** Anything else: reconnect with backoff. */
        BACKOFF
    }

    public static After after(int code) {
        switch (code) {
            case 4000: return After.REPLACED;
            case 4001: return After.SIGNED_OUT;
            case 4004: return After.RECONNECT_NOW;
            case 4008: return After.WAIT_A_MINUTE;
            default: return After.BACKOFF;
        }
    }

    public static JsonObject watch(String acct, boolean ai) {
        return watch(acct, ai, null);
    }

    /**
     * {@code watch}; {@code inv} true streams the inventory too, false switches it off on an account the socket already
     * watches (no new console snapshot), null leaves it out (an older service never sees the field).
     */
    public static JsonObject watch(String acct, boolean ai, @Nullable Boolean inv) {
        return watch(acct, ai, inv, null);
    }

    /** {@code watch} with the movement stream too ({@code move}: true on, false off, null left out), as {@code inv}. */
    public static JsonObject watch(String acct, boolean ai, @Nullable Boolean inv, @Nullable Boolean move) {
        return watch(acct, ai, inv, move, null);
    }

    /** {@code watch} with the auto stream too ({@code auto}: true on, false off, null left out), as {@code inv}. */
    public static JsonObject watch(String acct, boolean ai, @Nullable Boolean inv, @Nullable Boolean move, @Nullable Boolean auto) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "watch");
        o.addProperty("acct", acct);
        if (ai) o.addProperty("ai", true);
        if (inv != null) o.addProperty("inv", inv);
        if (move != null) o.addProperty("move", move);
        if (auto != null) o.addProperty("auto", auto);
        return o;
    }

    public static JsonObject unwatch(String acct) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "unwatch");
        o.addProperty("acct", acct);
        return o;
    }

    /** {@code {"t":"keep"}}: renews the watches' leases every 5 minutes while the screen is up. */
    public static final String KEEP = "{\"t\":\"keep\"}";
    /** Exactly these bytes, every 30-45 s: the Durable Object's auto-response answers without waking it. */
    public static final String PING = "{\"t\":\"ping\"}";
    public static final long KEEP_MS = 5 * 60_000;
    public static final long PING_MIN_MS = 30_000;
    public static final long PING_MAX_MS = 45_000;
    /** Nothing within this long of a ping: the socket is gone. */
    public static final long PONG_WAIT_MS = 20_000;
}
