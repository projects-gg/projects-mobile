package gg.projects.mobile.social;

import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.ConnectionPool;
import okhttp3.EventListener;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * The friends service's HTTP API (services/social README "HTTP API"), called on a worker thread.
 * JSON only; the session token goes in the {@code Authorization} header, never in a URL or a log.
 * Retries follow the README: a GET or DELETE is tried once more when the connection failed or a
 * gateway gave up (502/504); any request goes once more when it failed on the idle connection kept
 * from an earlier one (closed meanwhile, so the service never saw it); everything else fails at once
 * with a {@link SocialProblem}.
 */
public final class SocialApi {
    private static final String TAG = "ProjectsSocial";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final int MAX_BODY = 512 * 1024;

    private final OkHttpClient mClient;
    private final String mBase;
    private final String mUserAgent;
    @Nullable
    private volatile String mToken;
    /** The session a worker thread's requests belong to (set around each task), when not the current one. */
    private final ThreadLocal<String> mBoundToken = new ThreadLocal<>();

    public SocialApi(String base, String userAgent) {
        mBase = base.endsWith("/") ? base : base + "/";
        mUserAgent = userAgent;
        mClient = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                // The presence socket's keep-alive: a protocol ping every ~45 s, answered by Cloudflare
                // without waking the hub; a missing pong closes the socket and the app reconnects.
                .pingInterval(45, TimeUnit.SECONDS)
                // Few, short requests: one idle connection is enough and it goes after a minute.
                .connectionPool(new ConnectionPool(1, 1, TimeUnit.MINUTES))
                .retryOnConnectionFailure(false)
                // M20: notes whether a request opened a connection of its own (see send()).
                .eventListenerFactory(call -> {
                    final Attempt attempt = call.request().tag(Attempt.class);
                    if (attempt == null) return EventListener.NONE;
                    return new EventListener() {
                        @Override
                        public void connectStart(Call c, InetSocketAddress address, Proxy proxy) {
                            attempt.newConnection = true;
                        }
                    };
                })
                .build();
    }

    /** One try of a request: did it open a new connection, or reuse the idle one. */
    private static final class Attempt {
        volatile boolean newConnection;
    }

    public String base() {
        return mBase;
    }

    OkHttpClient client() {
        return mClient;
    }

    String userAgent() {
        return mUserAgent;
    }

    public void setToken(@Nullable String token) {
        mToken = token;
    }

    @Nullable
    String token() {
        return mToken;
    }

    /**
     * Binds this worker thread's requests to one session's token until {@code null} is bound again: a
     * request queued before a sign-out or a new sign-in still goes as the session that asked for it.
     */
    void bind(@Nullable String token) {
        if (token == null) mBoundToken.remove();
        else mBoundToken.set(token);
    }

    // ---- account and sign-in ----

    @WorkerThread
    public void health() throws SocialProblem {
        JsonObject o = send("GET", "v1/health", null, false, false);
        if (o == null || !Json.bool(o, "ok", false)) throw SocialProblem.unavailable("health");
    }

    /** {@code POST /v1/auth/claim}: {@code {token, me}}. */
    @WorkerThread
    public JsonObject claim(String verifier, String code, String device) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("verifier", verifier);
        body.addProperty("code", code);
        body.addProperty("device", device);
        JsonObject o = send("POST", "v1/auth/claim", body, false, false);
        if (o == null || Json.str(o, "token") == null || Json.obj(o, "me") == null) throw SocialProblem.unavailable("claim");
        return o;
    }

    /**
     * SOC-ID: {@code GET /v1/auth/providers} (no session): the ways in offered now. A service from before SOC-ID has no
     * such route: Discord only.
     */
    @WorkerThread
    public SignInOptions providers() throws SocialProblem {
        try {
            return SignInOptions.read(send("GET", "v1/auth/providers", null, false, false));
        } catch (SocialProblem problem) {
            if (problem.status == 404) return SignInOptions.DISCORD_ONLY;
            throw problem;
        }
    }

    /**
     * SOC-ID: {@code POST /v1/me/identities/link {provider, challenge}} → {@code {url}}: the page that proves the
     * account (when this session's sign-in is older than 10 minutes) and then signs in to {@code provider}.
     */
    @WorkerThread
    public String linkIdentity(String provider, String challenge) throws SocialProblem {
        String url = Json.str(require(send("POST", "v1/me/identities/link", identityBody(provider, challenge), true, false)), "url");
        if (url == null) throw SocialProblem.unavailable("no url");
        return url;
    }

    /**
     * SOC-ID: {@code POST /v1/me/identities/unlink {provider, challenge}} → {@code {url}} (the browser proves a way in
     * that stays first) or {@code {me}} (this session's sign-in is fresh: done).
     */
    @WorkerThread
    public JsonObject unlinkIdentity(String provider, String challenge) throws SocialProblem {
        JsonObject o = require(send("POST", "v1/me/identities/unlink", identityBody(provider, challenge), true, false));
        if (Json.str(o, "url") == null && Json.obj(o, "me") == null) throw SocialProblem.unavailable("no url or me");
        return o;
    }

    /** SOC-ID: {@code POST /v1/me/identities/claim {verifier, code}} → {@code {me}} (a link or a removal done). */
    @WorkerThread
    public JsonObject claimIdentity(String verifier, String code) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("verifier", verifier);
        body.addProperty("code", code);
        JsonObject me = Json.obj(require(send("POST", SignInFlow.CLAIM_IDENTITY, body, true, false)), "me");
        if (me == null) throw SocialProblem.unavailable("claim without me");
        return me;
    }

    /**
     * HESAP-KURTARMA: {@code POST /v1/me/identities/merge {offer}} → {@code {me}}: the account of a refused link's
     * offer merged into this one.
     */
    @WorkerThread
    public JsonObject mergeIdentities(String offer) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("offer", offer);
        JsonObject me = Json.obj(require(send("POST", "v1/me/identities/merge", body, true, false)), "me");
        if (me == null) throw SocialProblem.unavailable("merge without me");
        return me;
    }

    private static JsonObject identityBody(String provider, String challenge) {
        JsonObject body = new JsonObject();
        body.addProperty("provider", provider);
        body.addProperty("challenge", challenge);
        return body;
    }

    @WorkerThread
    public void logout() throws SocialProblem {
        send("POST", "v1/auth/logout", null, true, false);
    }

    @WorkerThread
    public JsonObject me() throws SocialProblem {
        return require(send("GET", "v1/me", null, true, false));
    }

    @WorkerThread
    public JsonObject patchMe(JsonObject changes) throws SocialProblem {
        return require(send("PATCH", "v1/me", changes, true, false));
    }

    @WorkerThread
    public String rotateFriendCode() throws SocialProblem {
        String code = Json.str(require(send("POST", "v1/me/friend-code", null, true, false)), "friendCode");
        if (code == null) throw SocialProblem.unavailable("friend code");
        return code;
    }

    @WorkerThread
    public void deleteAccount() throws SocialProblem {
        send("DELETE", "v1/me", null, true, false);
    }

    // ---- friends ----

    /**
     * SOC9 (TEAM4-B): the light list ({@code crews=lite}: each crew's team in short, with its {@code rev}); an older
     * service ignores it and answers in full. {@link CrewDetails#resolve} puts the full crews in. M048 (SCALE-SOC):
     * {@code rel=1} also brings the profile ({@code me}, as {@code GET /v1/me}) and the relations version ({@code rel});
     * an older service sends neither.
     */
    @WorkerThread
    public JsonObject friends() throws SocialProblem {
        return require(send("GET", KeptLists.FROM, null, true, false));
    }

    /**
     * SOC9 (TEAM4-B): one crew's detail, {@code GET /v1/teams/:id} ({@code {team}}, ETag {@code "<rev>-<day>"}, kept as
     * it came): {@code etag} goes as {@code If-None-Match} (304: not modified); {@code team_not_found} (404: not a
     * member any more, or no such crew) is {@link CrewDetails.Detail.Status#GONE}.
     */
    @WorkerThread
    public CrewDetails.Detail teamDetail(String crewId, @Nullable String etag) throws SocialProblem {
        Answer answer;
        try {
            answer = exchange("GET", "v1/teams/" + segment(crewId), null, true, false, etag);
        } catch (SocialProblem problem) {
            if (problem.status == 404) return new CrewDetails.Detail(CrewDetails.Detail.Status.GONE, null, null);
            throw problem;
        }
        if (answer.status == 304) {
            return new CrewDetails.Detail(CrewDetails.Detail.Status.NOT_MODIFIED, answer.etag != null ? answer.etag : etag, null);
        }
        JsonObject team = Json.obj(answer.json, "team");
        if (team == null) throw SocialProblem.unavailable("no team");
        return new CrewDetails.Detail(CrewDetails.Detail.Status.OK, answer.etag, team);
    }

    /**
     * BADGES: the badge catalogue, {@code GET /v1/marks} (no session: it is public; ETag {@code "<rev>"}). {@code etag}
     * goes as {@code If-None-Match}: null when the catalogue is still that one (304), else the catalogue and its ETag.
     */
    @Nullable
    @WorkerThread
    public MarkStore.Kept markCatalog(@Nullable String etag) throws SocialProblem {
        Answer answer = exchange("GET", "v1/marks", null, false, false, etag);
        if (answer.status == 304) return null;
        MarkCatalog catalog = MarkCatalog.read(answer.json);
        if (catalog == null) throw SocialProblem.unavailable("not a badge catalogue");
        return new MarkStore.Kept(catalog, MarkStore.etag(answer.etag));
    }

    @WorkerThread
    public JsonObject lookup(String code) throws SocialProblem {
        return require(send("POST", "v1/friends/lookup", codeBody(code), true, false));
    }

    /** {@code 201 {status: "requested", user, sentAt}} or {@code 200 {status: "friends", friend}}. */
    @WorkerThread
    public JsonObject request(String code) throws SocialProblem {
        return require(send("POST", "v1/friends/requests", codeBody(code), true, false));
    }

    /**
     * FIX2 ({@code crewFriendRequests}): a friend request to a crewmate by their id, without their code;
     * the same answers as {@link #request}. Someone who is not a crewmate answers {@code 404 user_not_found}.
     */
    @WorkerThread
    public JsonObject requestCrewmate(String userId) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("user", id(userId));
        return require(send("POST", "v1/friends/requests", body, true, false));
    }

    @WorkerThread
    public JsonObject accept(String from) throws SocialProblem {
        return require(send("POST", "v1/friends/requests/" + id(from) + "/accept", null, true, false));
    }

    @WorkerThread
    public void decline(String from) throws SocialProblem {
        send("POST", "v1/friends/requests/" + id(from) + "/decline", null, true, false);
    }

    @WorkerThread
    public void cancelRequest(String to) throws SocialProblem {
        send("DELETE", "v1/friends/requests/" + id(to), null, true, false);
    }

    @WorkerThread
    public void removeFriend(String friend) throws SocialProblem {
        send("DELETE", "v1/friends/" + id(friend), null, true, false);
    }

    @WorkerThread
    public void block(String user) throws SocialProblem {
        send("PUT", "v1/blocks/" + id(user), null, true, false);
    }

    @WorkerThread
    public void unblock(String user) throws SocialProblem {
        send("DELETE", "v1/blocks/" + id(user), null, true, false);
    }

    // ---- phone notifications ----

    @WorkerThread
    public JsonObject putPushDevice(String token, String app, List<String> kinds) throws SocialProblem {
        return putPushDevice(token, app, kinds, false);
    }

    /**
     * SOC9: {@code tag} asks for the push tag ({@code "to": "tag"}): the answer's {@code to} is then this session's tag,
     * which the service's pushes carry instead of the Discord id ({@link PushTag}). Every registration states the whole
     * of it: one without {@code to} ends the opt-in.
     */
    @WorkerThread
    public JsonObject putPushDevice(String token, String app, List<String> kinds, boolean tag) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("token", token);
        body.addProperty("platform", "android");
        body.addProperty("app", app);
        JsonArray list = new JsonArray();
        for (String kind : kinds) list.add(kind);
        body.add("kinds", list);
        if (tag) body.addProperty("to", "tag");
        return require(send("PUT", "v1/push/device", body, true, false));
    }

    @WorkerThread
    public void deletePushDevice() throws SocialProblem {
        send("DELETE", "v1/push/device", null, true, false);
    }

    // ---- crews ----

    @WorkerThread
    public JsonObject teams() throws SocialProblem {
        return require(send("GET", "v1/teams", null, true, false));
    }

    @WorkerThread
    public JsonObject teamNotifications(JsonObject changes) throws SocialProblem {
        return require(send("PATCH", "v1/teams/notifications", changes, true, false));
    }

    /** {@code POST /v1/teams}: {@code 201 {team, invited}}. */
    @WorkerThread
    public JsonObject createTeam(JsonObject team) throws SocialProblem {
        return require(send("POST", "v1/teams", team, true, true));
    }

    @WorkerThread
    public JsonObject lookupTeam(String code) throws SocialProblem {
        return lookupTeam(code, false);
    }

    /** {@code multi}: TEAM4's rule (a player below {@code crewLimit} joins more crews; {@code relation: "limit"} at it). */
    @WorkerThread
    public JsonObject lookupTeam(String code, boolean multi) throws SocialProblem {
        return require(send("POST", "v1/teams/lookup", multi(codeBody(code), multi), true, false));
    }

    /** TEAM5: a crew by its invite link ({@code XXXX-XXXX-XXXX}); the answer is the code's, with {@code request}. */
    @WorkerThread
    public JsonObject lookupTeamByLink(String link, boolean multi) throws SocialProblem {
        return require(send("POST", "v1/teams/lookup", multi(linkBody(link), multi), true, false));
    }

    @WorkerThread
    public JsonObject joinTeam(String code) throws SocialProblem {
        return joinTeam(code, false);
    }

    @WorkerThread
    public JsonObject joinTeam(String code, boolean multi) throws SocialProblem {
        return require(send("POST", "v1/teams/join", multi(codeBody(code), multi), true, false));
    }

    /**
     * TEAM5: joins by the code or the invite link (exactly one of them); with {@code request} (only when
     * the service lists {@code requests}) a crew that approves newcomers answers {@code 202 {request}}
     * instead of {@code {team, invited}}.
     */
    @WorkerThread
    public JsonObject joinTeam(@Nullable String code, @Nullable String link, boolean multi, boolean request) throws SocialProblem {
        JsonObject body = link != null ? linkBody(link) : codeBody(code == null ? "" : code);
        if (request) body.addProperty("request", true);
        return require(send("POST", "v1/teams/join", multi(body, multi), true, false));
    }

    /** TEAM5: withdraws the player's waiting join request to {@code team} ({@code 204}). */
    @WorkerThread
    public void withdrawJoinRequest(String team) throws SocialProblem {
        send("DELETE", "v1/teams/requests/" + segment(team), null, true, false);
    }

    /**
     * TEAM6: asks to join the crew whose tag {@code via} wears, from the tag's card ({@code 202 {request}};
     * only while the service lists {@code badgeRequests}).
     */
    @WorkerThread
    public JsonObject requestFromBadge(String team, String via) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("via", id(via));
        return require(send("POST", "v1/teams/" + segment(team) + "/requests", body, true, false));
    }

    /** TEAM5: takes {@code user} into {@code team} ({@code permissions.admit}): {@code {team, invited}}. */
    @WorkerThread
    public JsonObject acceptJoinRequest(String team, String user) throws SocialProblem {
        return require(send("POST", "v1/teams/" + segment(team) + "/requests/" + id(user) + "/accept", null, true, false));
    }

    /** TEAM5: declines a join request, silently for its sender ({@code 204}). */
    @WorkerThread
    public void declineJoinRequest(String team, String user) throws SocialProblem {
        send("POST", "v1/teams/" + segment(team) + "/requests/" + id(user) + "/decline", null, true, false);
    }

    /** TEAM5: a new invite link for the crew (the old one stops at once): {@code {link, url}}. */
    @WorkerThread
    public JsonObject createInviteLink(String team) throws SocialProblem {
        return require(send("POST", "v1/teams/" + segment(team) + "/link", null, true, false));
    }

    /** TEAM5: the crew has no invite link any more ({@code 204}, also when it had none). */
    @WorkerThread
    public void deleteInviteLink(String team) throws SocialProblem {
        send("DELETE", "v1/teams/" + segment(team) + "/link", null, true, false);
    }

    /** {@code PATCH /v1/teams/:id} with fields that are not the crew's texts (TEAM5's {@code join}): {@code {team, invited}}. */
    @WorkerThread
    public JsonObject patchTeam(String team, JsonObject changes) throws SocialProblem {
        return require(send("PATCH", "v1/teams/" + segment(team), changes, true, false));
    }

    @WorkerThread
    public JsonObject acceptTeamInvite(String team) throws SocialProblem {
        return acceptTeamInvite(team, false);
    }

    @WorkerThread
    public JsonObject acceptTeamInvite(String team, boolean multi) throws SocialProblem {
        return require(send("POST", "v1/teams/invites/" + segment(team) + "/accept", multi ? multi(new JsonObject(), true) : null,
                true, false));
    }

    /** TEAM4: {@code PUT /v1/teams/order}: every crew of the player once, the primary first. */
    @WorkerThread
    public JsonObject crewOrder(List<String> order) throws SocialProblem {
        JsonObject body = new JsonObject();
        JsonArray list = new JsonArray();
        for (String id : order) list.add(segment(id));
        body.add("order", list);
        return require(send("PUT", "v1/teams/order", body, true, false));
    }

    /** TEAM4: the player's mute of one crew ({@code {muted, muteUntil?}}). */
    @WorkerThread
    public JsonObject crewNotifications(String team, JsonObject changes) throws SocialProblem {
        return require(send("PATCH", "v1/teams/" + segment(team) + "/notifications", changes, true, false));
    }

    // ---- reports and notices (MOD1) ----

    /** {@code POST /v1/reports}: {@code 201 {id, status}} or {@code 200 {duplicate: true}}. */
    @WorkerThread
    public JsonObject report(JsonObject body) throws SocialProblem {
        JsonObject answer = send("POST", "v1/reports", body, true, false);
        return answer == null ? new JsonObject() : answer;
    }

    /** The player saw these moderators' notes. */
    @WorkerThread
    public void noticesSeen(List<String> ids) throws SocialProblem {
        JsonObject body = new JsonObject();
        JsonArray list = new JsonArray();
        for (String id : ids) list.add(id);
        body.add("ids", list);
        send("POST", "v1/me/notices/seen", body, true, false);
    }

    private static JsonObject multi(JsonObject body, boolean multi) {
        if (multi) body.addProperty("multi", true);
        return body;
    }

    @WorkerThread
    public void declineTeamInvite(String team) throws SocialProblem {
        send("POST", "v1/teams/invites/" + segment(team) + "/decline", null, true, false);
    }

    @WorkerThread
    public void leaveTeam(String team) throws SocialProblem {
        send("POST", "v1/teams/" + segment(team) + "/leave", null, true, false);
    }

    @WorkerThread
    public void disbandTeam(String team) throws SocialProblem {
        send("DELETE", "v1/teams/" + segment(team), null, true, false);
    }

    @WorkerThread
    public void inviteToTeam(String team, String friend) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("to", id(friend));
        send("POST", "v1/teams/" + segment(team) + "/invites", body, true, false);
    }

    @WorkerThread
    public void removeMember(String team, String user) throws SocialProblem {
        send("DELETE", "v1/teams/" + segment(team) + "/members/" + id(user), null, true, false);
    }

    @WorkerThread
    public JsonObject handOver(String team, String to) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("to", id(to));
        return require(send("POST", "v1/teams/" + segment(team) + "/founder", body, true, false));
    }

    // ---- MOB-VOICE: voice chat's routes (README "Voice (VOICE-S1)", "Voice (VOICE-ROOMS)") ----

    /** {@code POST /v1/voice/crew {"crew","room"?}}: {@code {room, name, ticket}} for a crew room (none: its "Genel"). */
    @WorkerThread
    public JsonObject voiceCrew(String crew, @Nullable String room) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("crew", segment(crew));
        if (room != null) body.addProperty("room", room);
        return require(send("POST", "v1/voice/crew", body, true, false));
    }

    // ---- M053: SKIN1, the Minecraft link and the Projects skin (README "Minecraft link and Projects skin") ----

    /** {@code GET /v1/mc}: the link, the skin, the open jobs, the limits. */
    @WorkerThread
    public JsonObject mcState() throws SocialProblem {
        return require(send("GET", "v1/mc", null, true, false));
    }

    /** {@code POST /v1/mc/link {"name","pin"}}: {@code {job}} (202). */
    @WorkerThread
    public JsonObject mcLink(String name, String pin) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        body.addProperty("pin", pin);
        return require(send("POST", "v1/mc/link", body, true, false));
    }

    /** {@code DELETE /v1/mc/link}: {@code {job}} (202). */
    @WorkerThread
    public JsonObject mcUnlink() throws SocialProblem {
        return require(send("DELETE", "v1/mc/link", null, true, false));
    }

    /** {@code POST /v1/mc/link/check}: {@code {job}}, or {@code {link}} when the service knew it a moment ago. */
    @WorkerThread
    public JsonObject mcCheck() throws SocialProblem {
        return require(send("POST", "v1/mc/link/check", new JsonObject(), true, false));
    }

    /** {@code PUT /v1/mc/skin {"name","source"}}: {@code {job}} (202). */
    @WorkerThread
    public JsonObject mcSkin(String name, JsonObject source) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        body.add("source", source);
        return require(send("PUT", "v1/mc/skin", body, true, false));
    }

    /** {@code GET /v1/mc/jobs/:id}: {@code {job}}. */
    @WorkerThread
    public JsonObject mcJob(String id) throws SocialProblem {
        return require(send("GET", "v1/mc/jobs/" + segment(id), null, true, false));
    }

    /**
     * M053: {@code POST /v1/voice/crew/room {"crew","room","name"?,"max"?}} (204): a crew room's new name and people limit
     * ({@code max} null: no own limit; {@code keepMax} leaves it as it is).
     */
    @WorkerThread
    public void voiceCrewRoom(String crew, String room, @Nullable String name, boolean keepMax, @Nullable Integer max) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("crew", segment(crew));
        body.addProperty("room", room);
        if (name != null) body.addProperty("name", name);
        if (!keepMax) {
            if (max == null) body.add("max", com.google.gson.JsonNull.INSTANCE);
            else body.addProperty("max", max);
        }
        send("POST", "v1/voice/crew/room", body, true, false);
    }

    /** M053: {@code POST /v1/voice/crew/order {"crew","rooms":[…]}} (204): the crew's rooms in a new order ("Genel" first). */
    @WorkerThread
    public void voiceCrewOrder(String crew, List<String> rooms) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("crew", segment(crew));
        com.google.gson.JsonArray ids = new com.google.gson.JsonArray();
        for (String id : rooms) ids.add(id);
        body.add("rooms", ids);
        send("POST", "v1/voice/crew/order", body, true, false);
    }

    /**
     * M053: {@code POST /v1/voice/crew/remove {"crew","room","empty"}} (204): deletes a crew room; with {@code empty} only
     * while nobody is in it ({@code 409 room_not_empty}), else the people in it move to "Genel".
     */
    @WorkerThread
    public void voiceCrewRemove(String crew, String room, boolean empty) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("crew", segment(crew));
        body.addProperty("room", room);
        body.addProperty("empty", empty);
        send("POST", "v1/voice/crew/remove", body, true, false);
    }

    /** {@code POST /v1/voice/crew/new {"crew"}}: a new room of the crew ({@code {room, name, ticket}}). */
    @WorkerThread
    public JsonObject voiceCrewNew(String crew) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("crew", segment(crew));
        return require(send("POST", "v1/voice/crew/new", body, true, false));
    }

    /**
     * MOB-VOICE: {@code POST /v1/voice/ring {"room","answer"}}: the answer to a ring that came as a push (it carries no
     * ticket): {@code join} gets {@code {room, ticket}}, {@code decline} ends the ring on every device (204).
     */
    @Nullable
    @WorkerThread
    public JsonObject voiceRing(String room, boolean join) throws SocialProblem {
        JsonObject body = new JsonObject();
        body.addProperty("room", room);
        body.addProperty("answer", join ? "join" : "decline");
        return send("POST", "v1/voice/ring", body, true, false);
    }

    /** M051: the answer to {@link #voiceThumb}: a JPEG, "you may not see it" ({@code locked}), or nothing yet. */
    public static final class Thumb {
        public enum Kind { IMAGE, LOCKED, NONE }

        public final Kind kind;
        @Nullable public final byte[] jpeg;

        Thumb(Kind kind, @Nullable byte[] jpeg) {
            this.kind = kind;
            this.jpeg = jpeg;
        }
    }

    /** A share's picture is at most 24 KB; anything much larger is not one. */
    private static final int MAX_THUMB = 64 * 1024;

    /**
     * M051 (SHARE-LIVE, share-live.md §3): {@code GET /v1/voice/thumb?room=&u=&n=}, the last small picture of {@code u}'s
     * share {@code n} in {@code room}: 200 a JPEG, 403 {@code {"locked":true}}, 404 none (no share, no picture yet, a block,
     * or a room the player cannot see). Ids never reach the log.
     */
    @WorkerThread
    public Thumb voiceThumb(String room, String user, int n) throws SocialProblem {
        if (!gg.projects.mobile.voice.VoiceWire.isRoomId(room) || n < 1 || n > 255) {
            throw new SocialProblem(SocialProblem.Kind.FAILED, 0, "bad id", 0);
        }
        String token = mBoundToken.get() != null ? mBoundToken.get() : mToken;
        if (token == null) throw new SocialProblem(SocialProblem.Kind.SIGNED_OUT, 401, "no session", 0);
        Request request = new Request.Builder()
                .url(mBase + "v1/voice/thumb?room=" + room + "&u=" + id(user) + "&n=" + n)
                .header("User-Agent", mUserAgent)
                .header("Accept", "image/jpeg")
                .header("Authorization", "Bearer " + token)
                .get()
                .build();
        try (Response response = mClient.newCall(request).execute()) {
            int status = response.code();
            if (status == 200) {
                ResponseBody body = response.body();
                byte[] bytes = body == null || body.contentLength() > MAX_THUMB ? null : body.bytes();
                if (bytes == null || bytes.length == 0 || bytes.length > MAX_THUMB) return new Thumb(Thumb.Kind.NONE, null);
                return new Thumb(Thumb.Kind.IMAGE, bytes);
            }
            if (status == 403) return new Thumb(Thumb.Kind.LOCKED, null);
            if (status == 404) return new Thumb(Thumb.Kind.NONE, null);
            String text = readBody(response.body());
            Log.i(TAG, "GET v1/voice/thumb -> " + status);
            throw SocialProblem.of(status, text, response.header("Retry-After"), false);
        } catch (IOException e) {
            throw SocialProblem.unavailable(e.getClass().getSimpleName());
        }
    }

    // ---- MOB-PARITY: sessions, friend categories, crew moderators and texts ----

    /** {@code GET /v1/sessions}: {@code {sessions: [{id, device, app, via, createdOn, lastUsedOn, current}]}}. */
    @WorkerThread
    public JsonObject sessions() throws SocialProblem {
        return require(send("GET", "v1/sessions", null, true, false));
    }

    /** {@code DELETE /v1/sessions/:id} (16 hex characters): that device signs out. */
    @WorkerThread
    public void revokeSession(String session) throws SocialProblem {
        if (session == null || !session.matches("[0-9a-f]{16}")) throw new SocialProblem(SocialProblem.Kind.FAILED, 0, "bad id", 0);
        send("DELETE", "v1/sessions/" + session, null, true, false);
    }

    /** {@code POST /v1/sessions/revoke-others}: {@code {revoked}}, every other device signed out. */
    @WorkerThread
    public int revokeOtherSessions() throws SocialProblem {
        return (int) Json.num(require(send("POST", "v1/sessions/revoke-others", null, true, false)), "revoked", 0);
    }

    /** {@code PUT /v1/friends/groups} with {@code {groups, members}}: the new {@code version}. */
    @WorkerThread
    public long saveFriendGroups(FriendGroups groups) throws SocialProblem {
        return Json.num(require(send("PUT", "v1/friends/groups", groups.body(), true, false)), "version", 0);
    }

    /** {@code PUT} or {@code DELETE /v1/teams/:id/moderators/:user} (the leader names or un-names a moderator). */
    @WorkerThread
    public void setModerator(String team, String user, boolean moderator) throws SocialProblem {
        send(moderator ? "PUT" : "DELETE", "v1/teams/" + segment(team) + "/moderators/" + id(user), null, true, false);
    }

    /**
     * {@code PATCH /v1/teams/:id} that may change the crew's name, tag or motto ({@code teamText}: a 429 then means the
     * day's ten): {@code {team, invited}}.
     */
    @WorkerThread
    public JsonObject editTeam(String team, JsonObject changes, boolean texts) throws SocialProblem {
        return require(send("PATCH", "v1/teams/" + segment(team), changes, true, texts));
    }

    // ---- MOB-PARITY: "Ekip bul" (CREW-DISCOVER; README "Crew discovery") ----

    /** {@code GET /v1/discover} with the kept copy's ETag ({@code 304}: unchanged). {@code 404 discover_off}: off. */
    @WorkerThread
    Answer discoverListing(@Nullable String etag) throws SocialProblem {
        return exchange("GET", "v1/discover", null, true, false, etag);
    }

    /** {@code POST /v1/discover/:id/join {multi?}}: {@code {team, invited}} (in), {@code {request}} (asked). */
    @WorkerThread
    public JsonObject discoverJoin(String team, boolean multi) throws SocialProblem {
        JsonObject body = new JsonObject();
        if (multi) body.addProperty("multi", true);
        return require(send("POST", "v1/discover/" + segment(team) + "/join", body, true, false));
    }

    /** The leader's block: {@code GET}, {@code PUT {text, tags}}, {@code DELETE /v1/teams/:id/discover}: {@code {discover}}. */
    @WorkerThread
    public JsonObject discoverStatus(String team, String method, @Nullable JsonObject body) throws SocialProblem {
        return require(send(method, "v1/teams/" + segment(team) + "/discover", body, true, false));
    }

    // ---- plumbing ----

    private static JsonObject codeBody(String code) {
        JsonObject body = new JsonObject();
        body.addProperty("code", code);
        return body;
    }

    private static JsonObject linkBody(String link) {
        JsonObject body = new JsonObject();
        body.addProperty("link", link);
        return body;
    }

    /** A user id in a path: digits only (ids come from the service; anything else is refused). */
    private static String id(String userId) throws SocialProblem {
        if (!SocialModel.isUserId(userId)) throw new SocialProblem(SocialProblem.Kind.FAILED, 0, "bad id", 0);
        return userId;
    }

    /** A crew id in a path: 16 hex characters today; letters, digits, _ and - at most. */
    private static String segment(String value) throws SocialProblem {
        if (value == null || !value.matches("[A-Za-z0-9_-]{1,64}")) throw new SocialProblem(SocialProblem.Kind.FAILED, 0, "bad id", 0);
        return value;
    }

    private static JsonObject require(@Nullable JsonObject o) throws SocialProblem {
        if (o == null) throw SocialProblem.unavailable("empty answer");
        return o;
    }

    /**
     * Sends one request. Returns the answer's JSON (null for 204); throws for anything else.
     * {@code teamText}: the request changes a crew's name, tag or motto (a 429 means the day's ten).
     */
    @Nullable
    @WorkerThread
    JsonObject send(String method, String path, @Nullable JsonObject body, boolean authorized, boolean teamText)
            throws SocialProblem {
        return exchange(method, path, body, authorized, teamText, null).json;
    }

    /** An answer: its status, its ETag and its JSON (null for 204 and 304). */
    static final class Answer {
        final int status;
        @Nullable
        final String etag;
        @Nullable
        final JsonObject json;

        Answer(int status, @Nullable String etag, @Nullable JsonObject json) {
            this.status = status;
            this.etag = etag;
            this.json = json;
        }
    }

    /** {@link #send}, with {@code If-None-Match} when {@code ifNoneMatch} is set (a 304 is then an answer too). */
    @WorkerThread
    Answer exchange(String method, String path, @Nullable JsonObject body, boolean authorized, boolean teamText,
                    @Nullable String ifNoneMatch) throws SocialProblem {
        boolean idempotent = method.equals("GET") || method.equals("DELETE");
        int tries = idempotent ? 2 : 1;
        SocialProblem last = null;
        for (int attempt = 0; attempt < tries; attempt++) {
            Attempt tried = new Attempt();
            Request.Builder request = new Request.Builder()
                    .url(mBase + path)
                    .tag(Attempt.class, tried)
                    .header("User-Agent", mUserAgent)
                    .header("Accept", "application/json");
            String bound = mBoundToken.get();
            String token = bound != null ? bound : mToken;
            if (authorized) {
                if (token == null) throw new SocialProblem(SocialProblem.Kind.SIGNED_OUT, 401, "no session", 0);
                request.header("Authorization", "Bearer " + token);
            }
            if (ifNoneMatch != null) request.header("If-None-Match", ifNoneMatch);
            RequestBody requestBody = body != null ? RequestBody.create(body.toString(), JSON)
                    : (method.equals("POST") || method.equals("PUT") || method.equals("PATCH")) ? RequestBody.create(new byte[0], null) : null;
            request.method(method, requestBody);
            try (Response response = mClient.newCall(request.build()).execute()) {
                int status = response.code();
                String text = readBody(response.body());
                String etag = response.header("ETag");
                if (status == 204) return new Answer(status, etag, null);
                if (status == 304 && ifNoneMatch != null) return new Answer(status, etag, null);
                if (status >= 200 && status < 300) {
                    JsonObject o = Json.parseObject(text);
                    if (o == null) throw SocialProblem.unavailable("not JSON");
                    return new Answer(status, etag, o);
                }
                SocialProblem problem = SocialProblem.of(status, text, response.header("Retry-After"), teamText);
                Log.i(TAG, method + " " + route(path) + " -> " + status + (problem.code == null ? "" : " " + problem.code));
                if (idempotent && (status == 502 || status == 504) && attempt + 1 < tries) {
                    last = problem;
                    continue;
                }
                throw problem;
            } catch (IOException e) {
                Log.i(TAG, method + " " + route(path) + " failed: " + e.getClass().getSimpleName()
                        + (tried.newConnection ? "" : " (idle connection)"));
                last = SocialProblem.unavailable(e.getClass().getSimpleName());
                // M20: the idle connection the server (or a NAT) had already closed. The request never
                // reached the service, so even a POST goes once more, on a new connection (the way
                // browsers and hyper do it). A timeout is not that: the service may have it.
                if (!idempotent && attempt == 0 && !tried.newConnection && !(e instanceof InterruptedIOException)) {
                    mClient.connectionPool().evictAll();
                    tries = 2;
                }
                if (attempt + 1 >= tries) throw last;
            }
        }
        throw last == null ? SocialProblem.unavailable("no answer") : last;
    }

    /** The path with ids taken out, for logs (no ids or codes in the log). */
    static String route(String path) {
        return path.replaceAll("\\d{17,20}", ":id").replaceAll("/teams/((?:invites|requests)/)?[0-9a-f]{16}", "/teams/$1:team");
    }

    private static String readBody(@Nullable ResponseBody body) throws IOException {
        if (body == null) return "";
        long length = body.contentLength();
        if (length > MAX_BODY) throw new IOException("answer too large");
        byte[] bytes = body.bytes();
        if (bytes.length > MAX_BODY) throw new IOException("answer too large");
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }
}
