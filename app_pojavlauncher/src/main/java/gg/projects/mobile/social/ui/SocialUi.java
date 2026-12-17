package gg.projects.mobile.social.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;

import gg.projects.mobile.social.SocialModel.Presence;
import gg.projects.mobile.social.SocialModel.Profile;
import gg.projects.mobile.social.SocialProblem;
import gg.projects.mobile.social.SocialService;
import gg.projects.mobile.ui.Haptics;

/** Shared pieces of the friends screens: texts for presence and problems, the join question. */
public final class SocialUi {
    private SocialUi() {}

    /**
     * Leaves a friends screen (as back does), safely from {@code onResume} or an answer that comes late:
     * nothing while the activity saves its state, and asking twice pops it once (the screens are opened
     * with {@link Tools#swapFragment}, whose back stack entry is the class name).
     */
    public static void leave(Fragment fragment) {
        if (!fragment.isAdded() || fragment.isRemoving()) return;
        FragmentManager manager = fragment.getParentFragmentManager();
        if (manager.isStateSaved()) return;
        manager.popBackStack(fragment.getClass().getName(), FragmentManager.POP_BACK_STACK_INCLUSIVE);
    }

    /** Opens a screen from a fragment that is on screen now (an answer that comes after the player left opens nothing). */
    public static void open(Fragment from, Class<? extends Fragment> screen, String tag) {
        open(from, screen, tag, null);
    }

    public static void open(Fragment from, Class<? extends Fragment> screen, String tag, @Nullable android.os.Bundle args) {
        if (!from.isAdded() || !from.isResumed() || from.getParentFragmentManager().isStateSaved()) return;
        Tools.swapFragment(from.requireActivity(), screen, tag, args);
    }

    /**
     * SOC9: {@link #presenceText} for a line on screen, as the launcher draws it. In the game the place is bone, then a
     * plain space, then the version in ash, so colour does the separating (no middle dot, the house rule); on Projects
     * the line is jade ("Katıl" leads there) and the place stays jade. A reader hears "Projects'te 1.21.4".
     */
    public static CharSequence presenceLine(Context context, Presence presence) {
        String text = presenceText(context, presence);
        if (!presence.playing() || presence.ver == null || !text.endsWith(" " + presence.ver)) return text;
        android.text.SpannableString line = new android.text.SpannableString(text);
        int place = text.length() - presence.ver.length() - 1;
        if (!presence.onProjects()) {
            line.setSpan(new android.text.style.ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(context,
                    R.color.projects_bone_100)), 0, place, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        line.setSpan(new android.text.style.ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(context,
                R.color.projects_ash_400)), place + 1, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return line;
    }

    /**
     * CREW-PLUS: {@link #presenceLine} with how long a friend has been playing after it (the friend list and card): a
     * small clock in ash, then "25 dk" in ash, as the launcher draws it (the clock says "for", where a bare "1 sa" could
     * read as "1 saat önce"). A reader hears "25 dakikadır oyunda". Without a time it is the line as it was.
     */
    public static CharSequence presenceLine(Context context, Presence presence, @Nullable gg.projects.mobile.social.PlayedTime.Played played) {
        CharSequence line = presenceLine(context, presence);
        if (played == null) return line;
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder(line);
        int tail = out.length();
        out.append(' ');
        android.graphics.drawable.Drawable clock = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.projects_ic_clock);
        int ash = androidx.core.content.ContextCompat.getColor(context, R.color.projects_ash_400);
        if (clock != null) {
            clock = clock.mutate();
            clock.setTint(ash);
            float dp = context.getResources().getDisplayMetrics().density;
            int size = Math.round(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 12,
                    context.getResources().getDisplayMetrics()));
            android.graphics.drawable.InsetDrawable inset = new android.graphics.drawable.InsetDrawable(clock, Math.round(2 * dp), 0,
                    Math.round(2 * dp), 0);
            inset.setBounds(0, 0, size + Math.round(4 * dp), size);
            int at = out.length();
            out.append(' ');
            int align = android.os.Build.VERSION.SDK_INT >= 29 ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER
                    : android.text.style.DynamicDrawableSpan.ALIGN_BASELINE;
            out.setSpan(new android.text.style.ImageSpan(inset, align), at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        out.append(playedText(context, played));
        out.setSpan(new android.text.style.ForegroundColorSpan(ash), tail, out.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new android.text.style.TtsSpan.TextBuilder(", " + playedSpoken(context, played)).build(), tail, out.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    /** CREW-PLUS: "25 dk", "1 sa". */
    public static String playedText(Context context, gg.projects.mobile.social.PlayedTime.Played played) {
        return context.getString(played.unit == gg.projects.mobile.social.PlayedTime.Unit.MINUTES
                ? R.string.projects_played_minutes : R.string.projects_played_hours, played.value);
    }

    /** CREW-PLUS: "25 dakikadır oyunda", for screen readers. */
    public static String playedSpoken(Context context, gg.projects.mobile.social.PlayedTime.Played played) {
        return context.getResources().getQuantityString(played.unit == gg.projects.mobile.social.PlayedTime.Unit.MINUTES
                ? R.plurals.projects_played_spoken_minutes : R.plurals.projects_played_spoken_hours, played.value, played.value);
    }

    /** Where a friend or crewmate is, in a few words; SOC9: in the game with the version after it ("Projects'te 1.21.4"). */
    public static String presenceText(Context context, Presence presence) {
        if (presence.playing()) return presence.withVersion(playingPlace(context, presence));
        if (presence.online()) {
            // MOB-VOICE: "Sesli sohbette" in the launcher (the desktop's friend row; in the game the place says more).
            gg.projects.mobile.voice.VoiceHub voice = gg.projects.mobile.voice.VoiceHub.instance();
            if (!presence.dnd && voice != null && voice.available() && voice.rings().inVoice(presence.id)) {
                return context.getString(R.string.projects_voice_in_voice);
            }
            return context.getString(presence.dnd ? R.string.projects_social_presence_dnd : R.string.projects_social_presence_launcher);
        }
        String seen = lastSeenText(context, presence.lastSeen);
        return seen != null ? seen : context.getString(R.string.projects_social_presence_offline);
    }

    private static String playingPlace(Context context, Presence presence) {
        if (presence.onProjects()) return context.getString(R.string.projects_social_on_projects);
        if ("singleplayer".equals(presence.where)) return context.getString(R.string.projects_social_presence_singleplayer);
        if ("other".equals(presence.where)) {
            return presence.host != null && !presence.host.isEmpty()
                    ? context.getString(R.string.projects_social_presence_other_host, presence.host)
                    : context.getString(R.string.projects_social_presence_other);
        }
        return context.getString(R.string.projects_social_presence_playing);
    }

    @Nullable
    public static String lastSeenText(Context context, @Nullable String lastSeen) {
        if (lastSeen == null) return null;
        switch (lastSeen) {
            case "today": return context.getString(R.string.projects_social_seen_today);
            case "yesterday": return context.getString(R.string.projects_social_seen_yesterday);
            case "week": return context.getString(R.string.projects_social_seen_week);
            case "long": return context.getString(R.string.projects_social_seen_long);
            default: return null;
        }
    }

    public static AvatarView.Dot dot(Presence presence) {
        if (!presence.online()) return AvatarView.Dot.NONE;
        if (presence.dnd) return AvatarView.Dot.DND;
        return presence.playing() ? AvatarView.Dot.PLAYING : AvatarView.Dot.LAUNCHER;
    }

    public static AvatarView.Dot statusDot(String status) {
        switch (status) {
            case "dnd": return AvatarView.Dot.DND;
            case "invisible": return AvatarView.Dot.INVISIBLE;
            default: return AvatarView.Dot.LAUNCHER;
        }
    }

    public static int statusLabel(String status) {
        switch (status) {
            case "dnd": return R.string.projects_social_status_dnd;
            case "invisible": return R.string.projects_social_status_invisible;
            default: return R.string.projects_social_status_online;
        }
    }

    /** The player's words for what went wrong (codes never shown). */
    public static String problemText(Context context, SocialProblem problem) {
        int id;
        switch (problem.kind) {
            case UNAVAILABLE: id = R.string.projects_social_error_unavailable; break;
            case SIGNED_OUT: id = R.string.projects_social_error_signed_out; break;
            case RATE_LIMITED:
                // SOC-ID: the day's three name changes and five changes of the linked accounts.
                if ("name_changes".equals(problem.item)) id = R.string.projects_name_today;
                else if ("identity_changes".equals(problem.item)) id = R.string.projects_identity_today;
                else id = R.string.projects_social_error_rate_limited;
                break;
            case NOT_A_CODE: id = R.string.projects_social_error_not_a_code; break;
            case NO_ONE_WITH_CODE: id = R.string.projects_social_error_no_one; break;
            case OWN_CODE: id = R.string.projects_social_error_own_code; break;
            case ALREADY_FRIENDS: id = R.string.projects_social_error_already_friends; break;
            case ALREADY_REQUESTED: id = R.string.projects_social_error_already_requested; break;
            case YOU_BLOCKED: id = R.string.projects_social_error_you_blocked; break;
            case LIST_FULL: id = R.string.projects_social_error_list_full; break;
            case THEIR_LIST_FULL: id = R.string.projects_social_error_their_list_full; break;
            case TOO_MANY_REQUESTS: id = R.string.projects_social_error_too_many_requests; break;
            case THEY_HAVE_TOO_MANY_REQUESTS: id = R.string.projects_social_error_they_have_too_many; break;
            case REQUEST_GONE: id = R.string.projects_social_error_request_gone; break;
            case FRIEND_GONE: id = R.string.projects_social_error_friend_gone; break;
            case NOT_A_CREW_CODE: id = R.string.projects_crew_not_code; break;
            case NO_CREW_WITH_CODE: id = R.string.projects_social_error_no_crew; break;
            case CREW_INVITE_GONE: id = R.string.projects_social_error_crew_invite_gone; break;
            case MEMBER_GONE: id = R.string.projects_social_error_member_gone; break;
            case ALREADY_IN_CREW: id = R.string.projects_social_error_already_in_crew; break;
            case ALREADY_MEMBER: id = R.string.projects_social_error_already_member; break;
            case CREW_FULL: id = R.string.projects_social_error_crew_full; break;
            case LEADER_ONLY: id = R.string.projects_social_error_leader_only; break;
            case NOT_PERMITTED: id = R.string.projects_social_error_not_permitted; break;
            case HAND_OVER_FIRST: id = R.string.projects_social_error_hand_over_first; break;
            case BLOCKED_SOMEONE_IN_CREW: id = R.string.projects_social_error_blocked_in_crew; break;
            case CREW_INVITES_FULL: id = R.string.projects_social_error_crew_invites_full; break;
            case CREW_NAME: id = R.string.projects_social_error_crew_name; break;
            case CREW_NAME_REJECTED: id = R.string.projects_social_error_crew_name_rejected; break;
            case CREW_TAG: id = R.string.projects_social_error_crew_tag; break;
            case CREW_MOTTO: id = R.string.projects_social_error_crew_motto; break;
            case CREW_MOTTO_REJECTED: id = R.string.projects_social_error_crew_motto_rejected; break;
            case CREW_TEXT_TODAY: id = R.string.projects_social_error_crew_text_today; break;
            case CALL_ACTIVE: id = R.string.projects_social_error_call_active; break;
            case CALL_ENDED: id = R.string.projects_social_error_call_ended; break;
            case NOT_IN_CREW: id = R.string.projects_social_error_not_in_crew; break;
            case CREW_LIMIT: {
                int limit = SocialService.get(context).state().crewLimit();
                if (limit > 0) return context.getResources().getQuantityString(R.plurals.projects_crews_limit, limit, limit);
                id = R.string.projects_social_error_crew_limit;
                break;
            }
            case CREWS_CHANGED: id = R.string.projects_crews_changed; break;
            case CALL_NEEDS_SERVER: id = R.string.projects_social_error_call_needs_server; break;
            case CALL_SERVER_HIDDEN: id = R.string.projects_social_error_call_server_hidden; break;
            case ACCOUNT_LIMITED: return limitedText(context, problem);
            case ACCOUNT_RESTRICTED: return restrictedText(context, problem.until == null ? 0 : problem.until);
            case SIGNUPS_CLOSED: id = R.string.projects_social_signups_closed; break;
            case TEXT_LOCKED: id = R.string.projects_social_error_text_locked; break;
            case TARGET_GONE: id = R.string.projects_report_gone; break;
            case BLOCKS_FULL: id = R.string.projects_social_error_blocks_full; break;
            case CHAT_OFF: id = R.string.projects_chat_off; break;
            case CHAT_MUTED:
                if (problem.until != null) return context.getString(R.string.projects_chat_muted_until, moment(context, problem.until));
                id = R.string.projects_chat_not_sent;
                break;
            case CHAT_REJECTED:
                id = "link".equals(problem.reason) ? R.string.projects_chat_link
                        : "phone".equals(problem.reason) ? R.string.projects_chat_phone
                        : "words".equals(problem.reason) || "invalid".equals(problem.reason) ? R.string.projects_chat_words
                        : R.string.projects_chat_not_sent;
                break;
            case MESSAGE_GONE: id = R.string.projects_chat_gone; break;
            case CHAT_NOT_PERMITTED: id = R.string.projects_chat_not_allowed; break;
            case CHAT_TOO_OLD: id = R.string.projects_chat_too_old; break;
            case APPROVAL_REQUIRED: id = R.string.projects_social_error_approval_required; break;
            case JOIN_REQUEST_GONE: id = R.string.projects_social_error_join_request_gone; break;
            case CREW_REQUESTS_FULL: id = R.string.projects_social_error_crew_requests_full; break;
            case TOO_MANY_JOIN_REQUESTS: id = R.string.projects_social_error_too_many_join_requests; break;
            case PLAN_TIME: id = R.string.projects_social_error_plan_time; break;
            case PLANS_FULL: id = R.string.projects_plans_full; break;
            case PLAN_EXISTS: id = R.string.projects_social_error_plan_exists; break;
            case PLAN_GONE: id = R.string.projects_social_error_plan_gone; break;
            case TEAM_HIDDEN: id = R.string.projects_badge_hidden_why; break;
            case BADGES_OFF: id = R.string.projects_badge_error_off; break;
            case BADGE_REQUEST_CLOSED: id = R.string.projects_badge_refused_closed; break;
            case BADGE_REQUESTS_TODAY: id = R.string.projects_badge_refused_today; break;
            case CHAT_REACTIONS_FULL:
                id = "kinds".equals(problem.reason) ? R.string.projects_reactions_kinds : R.string.projects_reactions_full;
                break;
            case CHAT_FEATURE_OFF: id = R.string.projects_chat2_feature_off; break;
            // SOC-ID: the profile name and the parts that need the account's own Discord.
            case NAME_INVALID: id = R.string.projects_name_chars; break;
            case NAME_REJECTED: id = R.string.projects_name_rejected; break;
            case DISCORD_REQUIRED: id = R.string.projects_discord_only; break;
            // SOC-ID: linked accounts (Microsoft unless the screen knows better: identityProblemText).
            case IDENTITY_NOT_LINKED:
            case PROVIDER_OFF:
            case IDENTITY_EXISTS:
            case IDENTITY_NOT_FOUND:
            case LAST_IDENTITY:
            case IDENTITY_TAKEN:
            case PROOF_FAILED:
            case IDENTITY_UNAVAILABLE:
            case AUTH_PENDING_GONE:
                return identityProblemText(context, problem, gg.projects.mobile.social.SignInFlow.MICROSOFT);
            case FAILED:
            default: id = R.string.projects_social_error_failed; break;
        }
        return context.getString(id);
    }

    /**
     * SOC-ID: what went wrong with a link, a removal or a sign-in with {@code provider}, naming it ("Bu Microsoft
     * hesabı başka bir Projects hesabına bağlı."); anything else as {@link #problemText}.
     */
    public static String identityProblemText(Context context, SocialProblem problem, @Nullable String provider) {
        String name = SocialService.providerName(provider);
        switch (problem.kind) {
            case IDENTITY_NOT_LINKED: return context.getString(R.string.projects_identity_not_linked, name);
            case PROVIDER_OFF: return context.getString(R.string.projects_identity_provider_off, name);
            case IDENTITY_EXISTS: return context.getString(R.string.projects_identity_exists, name);
            case IDENTITY_NOT_FOUND: return context.getString(R.string.projects_identity_not_found);
            case LAST_IDENTITY: return context.getString(R.string.projects_identity_last);
            case IDENTITY_TAKEN: return context.getString(R.string.projects_identity_taken, name);
            case PROOF_FAILED: return context.getString(R.string.projects_identity_proof_failed);
            case IDENTITY_UNAVAILABLE: return context.getString(R.string.projects_identity_unavailable, name);
            case AUTH_PENDING_GONE: return context.getString(R.string.projects_identity_pending_gone);
            case RATE_LIMITED:
                if ("identity_changes".equals(problem.item)) return context.getString(R.string.projects_identity_today);
                return problemText(context, problem);
            default: return problemText(context, problem);
        }
    }

    /**
     * Under "Tarayıcıda Discord'u onaylayın": what happens next; AUTH-HANDOFF: once it takes long, the button on the
     * browser's page that brings the player back (a browser may ask first, and a dismissed question is lost).
     */
    public static int waitingNote(boolean microsoft, boolean late) {
        if (late) return microsoft ? R.string.projects_sign_in_waiting_microsoft_hint : R.string.projects_social_waiting_hint;
        return microsoft ? R.string.projects_sign_in_waiting_microsoft_note : R.string.projects_social_waiting_note;
    }

    /** SOC-ID: the account's own age limits it ("Hesabın yeni olduğu için"), not a Discord account's. */
    public static boolean accountAge(Context context) {
        gg.projects.mobile.social.SocialModel.Me me = SocialService.get(context).state().me();
        return me != null && me.limited != null && me.limited.accountAge();
    }

    /** SOC-ID: a limited account's text {@code discord}, or its "Hesabın yeni olduğu için" twin {@code account}. */
    public static int limitedRes(Context context, int discord, int account) {
        return accountAge(context) ? account : discord;
    }

    /**
     * The "@username" under a name: the Discord handle, only while a Discord is linked (SOC-ID: an account without one
     * has no handle) and when it says more than the name; null otherwise.
     */
    @Nullable
    public static String handle(Profile profile) {
        if (!profile.hasDiscord() || profile.username.isEmpty() || profile.username.equals(profile.name())) return null;
        return "@" + profile.username;
    }

    /**
     * SPAM1: what a new Discord account may not do yet, where it happened ("Discord hesabın yeni olduğu
     * için ekip kuramazsın. 3 gün sonra açılır."); a daily cap says "bugün".
     */
    public static String limitedText(Context context, SocialProblem problem) {
        String item = problem.item == null ? "" : problem.item;
        long now = SocialService.nowSeconds();
        // SOC-ID: "Hesabın yeni olduğu için" when the account's own age limits it (opened with Microsoft).
        boolean own = accountAge(context);
        switch (item) {
            case gg.projects.mobile.social.SocialModel.Limited.CREW_FOUND: {
                int days = Math.max(1, gg.projects.mobile.social.SocialModel.Limited.daysLeft(problem.until == null ? now + 86_400 : problem.until, now));
                return context.getResources().getQuantityString(own ? R.plurals.projects_limited_no_crew_account
                        : R.plurals.projects_limited_no_crew, days, days);
            }
            case gg.projects.mobile.social.SocialModel.Limited.CREW_INVITES:
                return context.getString(own ? R.string.projects_limited_invites_today_account : R.string.projects_limited_invites_today);
            case gg.projects.mobile.social.SocialModel.Limited.CODE_LOOKUPS:
                return context.getString(own ? R.string.projects_limited_lookups_today_account : R.string.projects_limited_lookups_today);
            case gg.projects.mobile.social.SocialModel.Limited.CREW_LINK: {
                int days = Math.max(1, gg.projects.mobile.social.SocialModel.Limited.daysLeft(problem.until == null ? now + 86_400 : problem.until, now));
                return context.getResources().getQuantityString(own ? R.plurals.projects_limited_no_link_account
                        : R.plurals.projects_limited_no_link, days, days);
            }
            case gg.projects.mobile.social.SocialModel.Limited.CREW_PLANS: {
                int days = Math.max(1, gg.projects.mobile.social.SocialModel.Limited.daysLeft(problem.until == null ? now + 86_400 : problem.until, now));
                return context.getResources().getQuantityString(own ? R.plurals.projects_limited_no_plans_account
                        : R.plurals.projects_limited_no_plans, days, days);
            }
            default:
                return context.getString(own ? R.string.projects_limited_generic_account : R.string.projects_limited_generic);
        }
    }

    /** MOD1: "Hesabın 24 Ekim tarihine kadar kısıtlandı." or "Hesabın kalıcı olarak kısıtlandı." (the desktop's dates) */
    public static String restrictedText(Context context, long until) {
        if (until <= 0) return context.getString(R.string.projects_mod_restricted_forever);
        return context.getString(R.string.projects_mod_restricted_until, day(context, until));
    }

    /**
     * A day as the desktop writes it: "28 Ekim" / "28 October" (the year only when it is another one), for limits
     * counted in days.
     */
    public static String day(Context context, long seconds) {
        return gg.projects.mobile.ui.AppDates.day(context, seconds * 1000L, System.currentTimeMillis());
    }

    /** A moment: "22 Ekim 2026 21:30" / "22 October 2026 21:30" (the date in the app's language, 24 hours). */
    public static String moment(Context context, long seconds) {
        return gg.projects.mobile.ui.AppDates.dateTime(context, seconds * 1000L);
    }

    /** The community rules ("Topluluk kuralları"), in the browser. */
    public static void openRules(Activity activity) {
        gg.projects.mobile.ui.ProjectsUi.openUrl(activity, activity.getString(R.string.projects_mod_rules_url));
    }

    /**
     * A short notice. MOB1b: in the app's own line at the bottom (ActionToast, the look of the lines with "Geri al")
     * while the launcher is in front, so the app shows one kind of notice, not Android's white toast beside its own
     * dark line; Android's toast only over a sheet or a dialog (the line would sit under it) or with no screen up.
     */
    public static void toast(@Nullable Context context, String text) {
        show(context, text, false);
    }

    /** A notice that stays longer where Android's toast is used. */
    public static void toastLong(@Nullable Context context, String text) {
        show(context, text, true, null, null);
    }

    /**
     * CHAT-CALM: a notice with one action ("Sesi aç") in the app's line; where only Android's toast can show (a sheet
     * stays open, no screen is up) the words go without it.
     */
    public static void toastAction(@Nullable Context context, String text, String action, Runnable onAction) {
        show(context, text, true, action, onAction);
    }

    private static void show(@Nullable Context context, String text, boolean longer) {
        show(context, text, longer, null, null);
    }

    private static void show(@Nullable Context context, String text, boolean longer, @Nullable final String action,
                             @Nullable final Runnable onAction) {
        if (context == null) return;
        final Activity activity = context instanceof Activity ? (Activity) context : SocialService.get(context).uiActivity();
        final int length = longer ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT;
        if (activity == null || activity.isFinishing()) {
            Toast.makeText(context, text, length).show();
            return;
        }
        if (activity.hasWindowFocus()) {
            ActionToast.show(activity, text, action, onAction);
            return;
        }
        // A dialog or a sheet is up, or still closing (a notice after its button, "Mesaj silindi" after "Herkesten
        // sil"): the screen gets the focus back within a frame or two of a dismissal, then the line shows there; a
        // sheet that stays open keeps Android's toast over it.
        final Context app = context.getApplicationContext();
        activity.getWindow().getDecorView().postDelayed(() -> {
            if (!activity.isFinishing() && activity.hasWindowFocus()) ActionToast.show(activity, text, action, onAction);
            else Toast.makeText(app, text, length).show();
        }, 250);
    }

    public static void toastProblem(@Nullable Context context, SocialProblem problem, @Nullable View feedback) {
        if (context == null) return;
        if (feedback != null) Haptics.reject(feedback);
        show(context, problemText(context, problem), true);
    }

    /**
     * A question with one consequential choice ({@code confirm}) and "Vazgeç": the app's own dialog (QA-TASTE), the
     * choice the gold action.
     */
    public static void confirm(Activity activity, @Nullable String title, @Nullable String message, String confirm,
                               final Runnable onConfirm) {
        gg.projects.mobile.ui.ConfirmDialog.show(activity, title, message, confirm, false, onConfirm);
    }

    /** As {@link #confirm}, for a choice that is hard to take back (removing, blocking, deleting): the danger look. */
    public static void confirmDanger(Activity activity, @Nullable String title, @Nullable String message, String confirm,
                                     final Runnable onConfirm) {
        gg.projects.mobile.ui.ConfirmDialog.show(activity, title, message, confirm, true, onConfirm);
    }

    public static void copy(Context context, String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
    }

    public static void share(Activity activity, String text) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        try {
            activity.startActivity(Intent.createChooser(send, null));
        } catch (RuntimeException e) {
            copy(activity, "Projects", text);
            toast(activity, activity.getString(R.string.projects_social_copied));
        }
    }

    /**
     * "Discord'dan mesaj at": the friend's Discord profile (the Discord app opens it when installed); SOC-ID: the linked
     * Discord account's, nothing without one (the action is not offered then).
     */
    public static void openDiscord(Activity activity, Profile profile) {
        String url = profile.discordProfileUrl();
        if (url == null) return;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            toast(activity, activity.getString(R.string.projects_link_no_app));
        }
    }

    /**
     * "Katıl" (a friend on Projects, an invite, a crew call): FIX2's "Bağlan" question, then the Projects
     * profile through its join; with the game open, the game closes and comes back connecting
     * ({@link ConnectFlow}).
     */
    public static void joinProjects(final FragmentActivity activity) {
        ConnectFlow.projects(activity);
    }

    public static SocialService service(Context context) {
        return SocialService.get(context);
    }
}
