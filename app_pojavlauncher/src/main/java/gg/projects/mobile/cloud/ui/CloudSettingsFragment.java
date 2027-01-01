package gg.projects.mobile.cloud.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import net.kdt.pojavlaunch.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;

import gg.projects.mobile.cloud.CloudEdit;
import gg.projects.mobile.cloud.CloudModel;
import gg.projects.mobile.cloud.CloudProblem;
import gg.projects.mobile.cloud.CloudQuestions;
import gg.projects.mobile.cloud.CloudQuestions.Question;
import gg.projects.mobile.cloud.CloudServer;
import gg.projects.mobile.cloud.CloudService;
import gg.projects.mobile.cloud.CloudStatus;
import gg.projects.mobile.cloud.CloudText;
import gg.projects.mobile.cloud.CloudWords;
import gg.projects.mobile.cloud.auto.AutoSettings;
import gg.projects.mobile.mods.Motion;
import gg.projects.mobile.social.ui.BottomPanel;
import gg.projects.mobile.ui.Haptics;
import gg.projects.mobile.ui.Press;

/**
 * "Ayarlar" of a cloud account as the questions the site asks (PHONE-059, {@link CloudQuestions}): the list says each
 * question's answer in plain words, a question opens on its own page (back returns to the list): where it joins, how it
 * logs in, what it does then, what it answers, the auto modes the account has, and "Diğer Ayarlar" (anti-AFK, inventory,
 * movement, repeated commands, the console's language, names). Rows are edited in sheets. Changes wait in the screen until "Kaydet"; the
 * bar at the bottom shows while there are any, and leaving asks first. Secret lines are sealed on this phone when
 * saved; a server change seals revealed ones again and asks to retype the rest. A change made elsewhere meanwhile is
 * not overwritten: the screen offers the newer settings instead.
 */
public final class CloudSettingsFragment extends CloudScreen implements CloudRowSheet.Host {
    public static final String TAG = "ProjectsCloudSettingsFragment";
    /** What a save elsewhere refused, four strings per issue (place, index, field, problem). */
    private static final String ARG_ISSUES = "gg.projects.mobile.cloud.ISSUES";
    /** "Şifreyi düzelt": the settings open on the login line, marked with the server's answer. */
    private static final String ARG_PASSWORD = "gg.projects.mobile.cloud.PASSWORD";

    /** The question to open on (its name). */
    private static final String ARG_QUESTION = "gg.projects.mobile.cloud.QUESTION";

    /** The settings opened on one question (another screen's "Ayarları Açın"). */
    public static Bundle at(String account, Question question) {
        Bundle args = args(account);
        args.putString(ARG_QUESTION, question.name());
        return args;
    }

    public static Bundle password(String account) {
        Bundle args = args(account);
        args.putBoolean(ARG_PASSWORD, true);
        return args;
    }

    /**
     * The settings opened to fix what a save elsewhere refused (the inventory's "Aç"): those rows marked, on the first
     * one's question, as after a refused "Kaydet" here.
     */
    public static Bundle marked(String account, List<CloudEdit.Issue> issues) {
        Bundle args = args(account);
        ArrayList<String> flat = new ArrayList<>();
        for (CloudEdit.Issue i : issues) {
            flat.add(i.place);
            flat.add(String.valueOf(i.index));
            flat.add(i.field);
            flat.add(i.problem);
        }
        args.putStringArrayList(ARG_ISSUES, flat);
        return args;
    }

    @Nullable
    private CloudModel.Account mBase;
    private CloudEdit.Config mOriginal;
    private CloudEdit.Config mConfig;
    private String mName = "";
    private String mHost = "";
    private String mPort = "";
    private String mVersion = "auto";
    private String mLang = "tr";
    /** The open question; null shows the list. */
    @Nullable
    private Question mOpen;
    /** Login commands added in this visit: they stay under "Nasıl giriş yapsın?" until they are saved. */
    private final Set<String> mAddedLogins = new HashSet<>();
    /** Where the list stood when a question opened. */
    private int mListScroll;
    private final List<CloudEdit.Issue> mIssues = new ArrayList<>();
    /** "Yanlışsa bildir" by the refused text (MOD-W2): "" while it is sent, then the answer's words. */
    private final Map<String, String> mReports = new HashMap<>();
    private boolean mSaving;
    @Nullable
    private CloudModel.Account mConflict;
    @Nullable
    private CloudModel.Versions mVersions;
    @Nullable
    private SaveBar mBar;
    /** TABLET-M: the edits came back from before a rotation or a resize: the new view draws them once. */
    private boolean mRestored;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // TABLET-M: what was edited before a rotation or a resize (the launcher is made again) comes back.
        Kept kept = Kept.of(this);
        if (savedInstanceState != null && kept.has("base")) {
            mBase = kept.take("base");
            mOriginal = kept.take("original");
            mConfig = kept.take("config");
            mName = kept.take("name");
            mHost = kept.take("host");
            mPort = kept.take("port");
            mVersion = kept.take("version");
            mLang = kept.take("lang");
            mOpen = kept.take("open");
            Set<String> logins = kept.take("logins");
            if (logins != null) mAddedLogins.addAll(logins);
            Integer scroll = kept.take("scroll");
            mListScroll = scroll == null ? 0 : scroll;
            List<CloudEdit.Issue> issues = kept.take("issues");
            if (issues != null) mIssues.addAll(issues);
            Map<String, String> reports = kept.take("reports");
            if (reports != null) mReports.putAll(reports);
            mConflict = kept.take("conflict");
            mVersions = kept.take("versions");
            mRestored = mBase != null && mOriginal != null && mConfig != null;
        }
        kept.clear();
    }

    @Override
    public void onSaveInstanceState(@androidx.annotation.NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // A save on its way answers this copy of the screen; the next one reads the account afresh.
        if (mBase == null || mSaving) return;
        Kept kept = Kept.of(this);
        kept.put("base", mBase);
        kept.put("original", mOriginal);
        kept.put("config", mConfig);
        kept.put("name", mName);
        kept.put("host", mHost);
        kept.put("port", mPort);
        kept.put("version", mVersion);
        kept.put("lang", mLang);
        kept.put("open", mOpen);
        kept.put("logins", new HashSet<>(mAddedLogins));
        kept.put("scroll", mListScroll);
        kept.put("issues", new ArrayList<>(mIssues));
        kept.put("reports", new HashMap<>(mReports));
        kept.put("conflict", mConflict);
        kept.put("versions", mVersions);
    }

    @Override
    protected void created(View view) {
        Context c = view.getContext();
        head();
        if (mBottom != null) {
            mBar = new SaveBar(c, mBottom, () -> {
                if (mBase != null && !mSaving) begin(mBase);
            }, this::save);
        }
    }

    @Override
    protected void render() {
        CloudModel.Account a = account();
        if (a == null) {
            LinearLayout content = clear();
            if (content != null) content.addView(CloudUi.loading(ctx()));
            return;
        }
        mHeader.setCaption(a.name);
        if (mBase == null) {
            begin(a);
            return;
        }
        if (mRestored) {
            mRestored = false;
            head();
            draw();
            bar();
        }
        // A change made elsewhere while nothing is edited here: the screen shows it.
        if (a.rev != mBase.rev && !dirty() && !mSaving) begin(a);
    }

    private void begin(CloudModel.Account a) {
        mBase = a;
        mOriginal = CloudEdit.from(a.config);
        mConfig = mOriginal.copy();
        mName = a.name;
        mHost = a.server.host;
        mPort = a.server.port == 25565 || a.server.port == 0 ? "" : String.valueOf(a.server.port);
        mVersion = a.version == null || a.version.isEmpty() ? "auto" : a.version;
        mLang = "en".equals(a.lang) ? "en" : "tr";
        mIssues.clear();
        mAddedLogins.clear();
        mConflict = null;
        Question handedOpen = handedQuestion();
        if (handedOpen != null) mOpen = handedOpen;
        List<CloudEdit.Issue> handed = handedIssues();
        CloudEdit.Issue password = handedPassword();
        if (password != null) handed.add(0, password);
        if (!handed.isEmpty()) {
            mIssues.addAll(handed);
            mOpen = CloudQuestions.of(handed.get(0), mConfig, login());
        }
        // A mode the service took away meanwhile has no question any more.
        if (mOpen != null && !asked(a).contains(mOpen)) mOpen = null;
        head();
        draw();
        bar();
        if (mVersions == null) {
            mService.versions(new CloudService.Result<CloudModel.Versions>() {
                @Override
                public void ok(CloudModel.Versions value) {
                    mVersions = value;
                    if (alive() && (mOpen == null || mOpen == Question.SERVER) && !hasFocusedField()) draw();
                }

                @Override
                public void failed(CloudProblem problem) {}
            });
        }
    }

    /**
     * QA-TASTE / AFK-CLEAR: "Şifreyi düzelt" opened the settings: the login line (a command first, else a reply) marked
     * with what the server said, in its question; without one, the login question. Taken once.
     */
    @Nullable
    private CloudEdit.Issue handedPassword() {
        Bundle args = getArguments();
        if (args == null || !args.getBoolean(ARG_PASSWORD, false)) return null;
        args.remove(ARG_PASSWORD);
        for (int i = 0; i < mConfig.commands.size(); i++) {
            CloudEdit.Words w = mConfig.commands.get(i).words;
            if (isLogin(w)) return new CloudEdit.Issue("commands", i, "text", passwordProblem(w));
        }
        for (int i = 0; i < mConfig.rules.size(); i++) {
            CloudEdit.Words w = mConfig.rules.get(i).reply;
            if (isLogin(w)) return new CloudEdit.Issue("rules", i, "reply", passwordProblem(w));
        }
        mOpen = Question.LOGIN;
        return null;
    }

    private static boolean isLogin(CloudEdit.Words w) {
        return w.kind != CloudEdit.Words.Kind.PLAIN || gg.projects.mobile.cloud.CloudText.looksSensitive(w.text);
    }

    private static String passwordProblem(CloudEdit.Words w) {
        return w.kind == CloudEdit.Words.Kind.SEALED ? "wrongPasswordSealed" : "wrongPassword";
    }

    /** The account stopped on its login password: saving starts it again (AFK-CLEAR's "Kaydet ve başlat"). */
    private boolean stoppedOnPassword() {
        return mBase != null && mBase.hold != null && "cause".equals(mBase.hold.kind) && "wrongPassword".equals(mBase.hold.cause);
    }

    /** The issues {@link #marked} handed over, taken once: a later reload of the account shows the settings as they are. */
    private List<CloudEdit.Issue> handedIssues() {
        List<CloudEdit.Issue> out = new ArrayList<>();
        Bundle args = getArguments();
        ArrayList<String> flat = args == null ? null : args.getStringArrayList(ARG_ISSUES);
        if (flat == null) return out;
        args.remove(ARG_ISSUES);
        for (int i = 0; i + 3 < flat.size(); i += 4) {
            int index;
            try {
                index = Integer.parseInt(flat.get(i + 1));
            } catch (NumberFormatException e) {
                continue;
            }
            out.add(new CloudEdit.Issue(flat.get(i), index, flat.get(i + 2), flat.get(i + 3)));
        }
        return out;
    }

    /** The question {@link #at} asked for, taken once. */
    @Nullable
    private Question handedQuestion() {
        Bundle args = getArguments();
        String name = args == null ? null : args.getString(ARG_QUESTION);
        if (name == null) return null;
        args.remove(ARG_QUESTION);
        for (Question q : Question.values()) if (q.name().equals(name)) return q;
        return null;
    }

    /** The questions this account has, in the list's order (nothing of an auto mode while it is off for the service). */
    private static List<Question> asked(CloudModel.Account a) {
        List<Question> out = new ArrayList<>();
        for (Question q : Question.values()) {
            if (q == Question.FISHING && (a.features.fishing == null || !a.features.fishing.mode)) continue;
            if (q == Question.MINING && (a.features.mining == null || !a.features.mining.mode)) continue;
            out.add(q);
        }
        return out;
    }

    @Override
    public Set<String> login() {
        return CloudQuestions.loginIds(mOriginal, mAddedLogins);
    }

    @Override
    public void addedLogin(String rowId) {
        mAddedLogins.add(rowId);
    }

    /** A small mark before a row's line (the launcher's quiet info line). */
    private static void lineMark(CloudUi.Row row, @DrawableRes int icon, @ColorRes int tint) {
        Context c = row.line.getContext();
        Drawable mark = ContextCompat.getDrawable(c, icon);
        if (mark == null) return;
        mark = mark.mutate();
        mark.setTint(CloudUi.color(c, tint));
        int size = CloudUi.dp(c, 14);
        mark.setBounds(0, 0, size, size);
        row.line.setCompoundDrawablesRelative(mark, null, null, null);
        row.line.setCompoundDrawablePadding(CloudUi.dp(c, 6));
    }

    private boolean hasFocusedField() {
        View focused = getView() == null ? null : getView().findFocus();
        return focused instanceof EditText;
    }

    // ---- what changed ----

    private int portValue() {
        // Empty: the base's own form of the default (0 asks the server's SRV record; 0 and 25565 are one server).
        if (mPort.trim().isEmpty()) return mBase != null && mBase.server.port == 25565 ? 25565 : 0;
        try {
            return Integer.parseInt(mPort.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private boolean serverDirty() {
        if (mBase == null) return false;
        if (mHost.trim().isEmpty()) return true;
        return !CloudServer.sameServer(new CloudServer(mHost.trim(), Math.max(0, portValue())), mBase.server);
    }

    private boolean dirty() {
        if (mBase == null) return false;
        return !mName.equals(mBase.name) || serverDirty() || !mVersion.equals(mBase.version == null ? "auto" : mBase.version)
                || !mLang.equals("en".equals(mBase.lang) ? "en" : "tr") || !mConfig.same(mOriginal);
    }

    @Nullable
    private String issue(String place, int index, String field) {
        for (CloudEdit.Issue i : mIssues) {
            if (i.place.equals(place) && i.index == index && (field == null || i.field.equals(field))) {
                return CloudWords.issue(ctx(), i, mService.limits());
            }
        }
        return null;
    }

    /** The save's refusal of this row for its content (the only one "Yanlışsa bildir" goes under), or null. */
    @Nullable
    private CloudEdit.Issue contentIssue(String place, int index) {
        for (CloudEdit.Issue i : mIssues) {
            if (i.place.equals(place) && i.index == index && i.problem.startsWith("content/")) return i;
        }
        return null;
    }

    /**
     * The row with "Yanlışsa bildir" under it (MOD-W2): a quiet underlined link, bone, the screen's one gold stays "Kaydet";
     * once answered, one plain line in its place. An edit clears the refusal and the link with it, so the row's text now
     * is the refused one; it goes trimmed, 1 to 256 UTF-16 units (no link otherwise).
     */
    private View withReport(CloudUi.Row row, @Nullable String refused) {
        final String text = refused == null ? "" : refused.trim();
        if (text.isEmpty() || text.length() > 256) return row.view;
        Context c = ctx();
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.addView(row.view);
        String answer = mReports.get(text);
        if (answer != null && !answer.isEmpty()) {
            TextView line = CloudUi.text(c, answer, 13.5f, R.color.projects_ash_300, false);
            line.setPadding(CloudUi.dp(c, 56), 0, CloudUi.dp(c, 16), CloudUi.dp(c, 12));
            line.setLineSpacing(0, 1.15f);
            cell.addView(line);
            return cell;
        }
        boolean sending = answer != null;
        TextView link = CloudUi.text(c, getString(sending ? R.string.projects_cloud_report_sending : R.string.projects_cloud_report),
                14, R.color.projects_bone_100, false);
        link.setPaintFlags(link.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setMinHeight(CloudUi.dp(c, 48));
        link.setPadding(CloudUi.dp(c, 12), 0, CloudUi.dp(c, 12), 0);
        if (sending) {
            link.setEnabled(false);
            link.setAlpha(0.6f);
        } else {
            link.setBackgroundResource(R.drawable.projects_row_ripple);
            link.setOnClickListener(v -> report(text, v));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(CloudUi.dp(c, 44));
        lp.bottomMargin = CloudUi.dp(c, 4);
        cell.addView(link, lp);
        return cell;
    }

    /** One report at a time a text; its answer replaces the link (and is read out); other failures keep the link. */
    private void report(final String text, final View from) {
        final CloudModel.Account a = mBase;
        if (a == null || mReports.containsKey(text)) return;
        mReports.put(text, "");
        Haptics.tick(from);
        draw();
        mService.refusalReport(a.id, text, new CloudService.Result<JsonObject>() {
            @Override
            public void ok(JsonObject value) {
                if (!alive()) return;
                answered(text, getString(R.string.projects_cloud_report_sent));
            }

            @Override
            public void failed(CloudProblem problem) {
                if (!alive()) return;
                if (problem.is("not_refused")) {
                    answered(text, getString(R.string.projects_cloud_report_not_needed));
                } else if (problem.is("rate_limited")) {
                    answered(text, getString(R.string.projects_cloud_report_limit));
                } else {
                    mReports.remove(text);
                    draw();
                    problem(problem, null);
                }
            }
        });
    }

    private void answered(String text, String words) {
        mReports.put(text, words);
        draw();
        View root = getView();
        if (root != null) root.announceForAccessibility(words);
    }

    // ---- drawing ----

    /** The header names the open question, or the settings. */
    private void head() {
        mHeader.setTitle(getString(mOpen == null ? R.string.projects_cloud_settings : words(mOpen)));
    }

    private static int words(Question q) {
        switch (q) {
            case SERVER: return R.string.projects_questions_server;
            case LOGIN: return R.string.projects_questions_login;
            case JOIN: return R.string.projects_questions_join;
            case REPLIES: return R.string.projects_questions_replies;
            case FISHING: return R.string.projects_questions_fishing;
            case MINING: return R.string.projects_questions_mining;
            default: return R.string.projects_questions_more;
        }
    }

    /** What stands for a question's item while no installed game has its picture. */
    private static int icon(Question q) {
        switch (q) {
            case SERVER: return R.drawable.projects_ic_chat2_globe;
            case LOGIN: return R.drawable.projects_ic_lock_line;
            case JOIN: return R.drawable.projects_ic_terminal;
            case REPLIES: return R.drawable.projects_ic_chat;
            case FISHING: return R.drawable.projects_ic_fish_simple;
            case MINING: return R.drawable.projects_ic_pickaxe;
            default: return R.drawable.projects_ic_sliders;
        }
    }

    /** Opens a question, or the list (null): the new page comes in from the side it lies on. */
    private void go(@Nullable Question question) {
        if (question == mOpen) return;
        View typed = getView() == null ? null : getView().findFocus();
        if (typed instanceof EditText) {
            android.view.inputmethod.InputMethodManager keyboard =
                    (android.view.inputmethod.InputMethodManager) ctx().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(typed.getWindowToken(), 0);
        }
        final boolean in = question != null;
        if (in && mOpen == null && mScroll != null) mListScroll = mScroll.getScrollY();
        mOpen = question;
        head();
        draw();
        bar();
        final ScrollView scroll = mScroll;
        final View page = mContent;
        if (scroll == null || page == null) return;
        final int to = in ? 0 : mListScroll;
        scroll.scrollTo(0, to);
        // The new page is measured only now: a list longer than the question scrolls back after its layout.
        scroll.post(() -> scroll.scrollTo(0, to));
        page.animate().cancel();
        page.setAlpha(0f);
        boolean motion = Motion.enabled(page.getContext());
        page.setTranslationX(motion ? CloudUi.dp(page.getContext(), in ? 28 : -28) : 0);
        page.animate().alpha(1f).translationX(0f).setDuration(motion ? 220 : 120).setInterpolator(Motion.EASE_OUT).start();
    }

    /** The list: each question with its answer as the settings stand. */
    private void questions(LinearLayout content) {
        final Context c = ctx();
        final CloudModel.Account a = mBase;
        if (a == null) return;
        Set<String> login = login();
        List<View> rows = new ArrayList<>();
        for (final Question q : asked(a)) {
            rows.add(QuestionRow.of(c, q.item, icon(q), getString(words(q)), answer(a, q, login), changed(q, login), marked(q, login), v -> {
                Haptics.tick(v);
                go(q);
            }));
        }
        content.addView(CloudUi.gap(c, 8));
        content.addView(QuestionRow.group(c, rows));
    }

    private boolean changed(Question q, Set<String> login) {
        CloudModel.Account a = mBase;
        if (a == null) return false;
        if (q == Question.SERVER) return serverDirty() || !mVersion.equals(a.version == null ? "auto" : a.version);
        if (q == Question.MORE && (!mName.equals(a.name) || !mLang.equals("en".equals(a.lang) ? "en" : "tr"))) return true;
        return CloudQuestions.differs(q, mConfig, mOriginal, login);
    }

    /** Something in it must be fixed: a refused field, or a hidden line to type again for a new server. */
    private boolean marked(Question q, Set<String> login) {
        if (refused(q, login)) return true;
        if (!serverDirty()) return false;
        if (q == Question.REPLIES) {
            for (CloudEdit.Rule r : mConfig.rules) if (r.reply.kind == CloudEdit.Words.Kind.SEALED) return true;
        } else {
            for (CloudEdit.Command cmd : CloudQuestions.held(q, mConfig, login)) if (cmd.words.kind == CloudEdit.Words.Kind.SEALED) return true;
        }
        return false;
    }

    private boolean refused(Question q, Set<String> login) {
        for (CloudEdit.Issue i : mIssues) if (CloudQuestions.of(i, mConfig, login) == q) return true;
        return false;
    }

    private String answer(CloudModel.Account a, Question q, Set<String> login) {
        switch (q) {
            case SERVER: return CloudQuestions.server(CloudServer.joinAddress(mHost.trim(), mPort.trim()), "auto".equals(mVersion) ? "auto" : versionLabel(mVersion), mAnswers);
            case LOGIN: return CloudQuestions.login(mConfig, login, mAnswers);
            case JOIN: return CloudQuestions.join(mConfig, login, mAnswers);
            case REPLIES: return CloudQuestions.replies(mConfig, mAnswers);
            case FISHING: return CloudQuestions.fishing(fishingShown(a), a.features.fishing.limited != null, mAutoAnswers);
            case MINING: {
                AutoSettings.Mining shown = miningShown(a);
                String mc = a.version == null || "auto".equals(a.version) ? null : a.version;
                if (shown.enabled && shown.blocks != null && mService.cachedItemData(mc) == null) {
                    autoHost().needNames(() -> {
                        if (mOpen == null) draw();
                    });
                }
                return CloudQuestions.mining(shown, a.features.mining.limited != null, mAutoAnswers);
            }
            default: return getString(R.string.projects_answer_more);
        }
    }

    private AutoSettings.Fishing fishingShown(CloudModel.Account a) {
        return mConfig.fishing != null ? mConfig.fishing : a.config.fishing != null ? a.config.fishing : AutoSettings.Fishing.defaults();
    }

    private AutoSettings.Mining miningShown(CloudModel.Account a) {
        return mConfig.mining != null ? mConfig.mining : a.config.mining != null ? a.config.mining : AutoSettings.Mining.defaults();
    }

    private final CloudQuestions.Words mAnswers = new CloudQuestions.Words() {
        @Override
        public String server(String address, @Nullable String version) {
            return getString(R.string.projects_answer_server, address, version == null ? getString(R.string.projects_answer_version_auto) : version);
        }

        @Override
        public String login(String preview) {
            return getString(R.string.projects_answer_login, preview);
        }

        @Override
        public String loginMany(int count) {
            return getResources().getQuantityString(R.plurals.projects_answer_login_many, count, count);
        }

        @Override
        public String noLogin() {
            return getString(R.string.projects_answer_no_login);
        }

        @Override
        public String join(int delay, String text) {
            return getString(R.string.projects_answer_join, delay, text);
        }

        @Override
        public String joinMany(int count, String first) {
            return getString(R.string.projects_answer_join_many, count, first);
        }

        @Override
        public String noJoin() {
            return getString(R.string.projects_answer_no_join);
        }

        @Override
        public String replies(int count, String phrases) {
            return getResources().getQuantityString(R.plurals.projects_answer_replies, count, count, phrases);
        }

        @Override
        public String noReplies() {
            return getString(R.string.projects_answer_no_replies);
        }
    };

    private final CloudQuestions.AutoWords mAutoAnswers = new CloudQuestions.AutoWords() {
        @Override
        public String limited() {
            return getString(R.string.projects_auto_limited_short);
        }

        @Override
        public String fishing(boolean on) {
            return getString(on ? R.string.projects_answer_fishing_on : R.string.projects_answer_fishing_off);
        }

        @Override
        public String miningOff() {
            return getString(R.string.projects_answer_mining_off);
        }

        @Override
        public String miningAll() {
            return getString(R.string.projects_answer_mining_all);
        }

        @Override
        public String miningOne(String block) {
            return getString(R.string.projects_answer_mining_one, block);
        }

        @Override
        public String miningSome(int kinds) {
            return getString(R.string.projects_answer_mining_some, kinds);
        }

        @Override
        public String keep() {
            return getString(R.string.projects_answer_keep);
        }

        @Override
        public String command(String command) {
            return getString(R.string.projects_answer_command, command);
        }

        @Override
        public String look() {
            return getString(R.string.projects_answer_look);
        }

        @Override
        public String idle() {
            return getString(R.string.projects_answer_idle);
        }

        @Override
        public String itemName(String id) {
            return mService.itemName(accountId(), id, lang());
        }
    };

    private void draw() {
        LinearLayout content = clear();
        if (content == null || mBase == null) return;
        Context c = ctx();
        if (mConflict != null) {
            content.addView(CloudUi.notice(c, R.drawable.projects_ic_warning_circle, R.color.projects_caution_300,
                    getString(R.string.projects_cloud_settings_conflict)));
            final CloudModel.Account newer = mConflict;
            content.addView(CloudUi.textButton(c, getString(R.string.projects_cloud_settings_load_latest), v -> begin(newer)),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (mOpen == null) {
            questions(content);
            return;
        }
        switch (mOpen) {
            case SERVER: server(content); break;
            case LOGIN:
            case JOIN: commands(content, mOpen); break;
            case REPLIES: replies(content); break;
            case FISHING:
            case MINING: auto(content, mOpen); break;
            default: more(content); break;
        }
    }

    private interface Typed {
        void typed(String text);
    }

    private static void watch(EditText input, final Typed typed) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                typed.typed(s.toString());
            }
        });
    }

    private void server(LinearLayout content) {
        final Context c = ctx();
        final CloudModel.Account a = mBase;
        if (a == null) return;

        // One address, as Minecraft's own server list has it: the port, when the server needs one, after a colon at
        // the end (the launcher's AddressField; a separate "Port" field said "Otomatik" for "found by itself").
        CloudUi.Field host = CloudUi.field(c, getString(R.string.projects_cloud_settings_host), CloudServer.joinAddress(mHost, mPort), "play.projects.gg",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        host.input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(260)});
        String serverIssue = issue("general", -1, "server");
        host.setError(serverIssue != null ? serverIssue : issue("general", -1, "port"));
        // How many server changes this hour, only once one was made (the launcher's rule: "0/6" said nothing).
        if (a.serverChangesLimit > 0 && a.serverChangesUsed > 0) {
            host.setHelp(getString(R.string.projects_cloud_settings_server_changes, a.serverChangesUsed, a.serverChangesLimit));
        }
        watch(host.input, s -> {
            String[] split = CloudServer.splitAddress(s);
            mHost = split[0];
            mPort = split[1];
            bar();
        });
        content.addView(host.view);

        content.addView(CloudRowSheet.label(c, getString(R.string.projects_cloud_settings_version)));
        content.addView(picker(c, versionLabel(mVersion), v -> versions()));
        String versionIssue = issue("general", -1, "version");
        if (versionIssue != null) {
            TextView error = CloudRowSheet.error(c);
            CloudRowSheet.show(error, versionIssue);
            content.addView(error);
        }
    }

    /** "Diğer Ayarlar": what no question holds, in the site's order. */
    private void more(LinearLayout content) {
        final Context c = ctx();
        final CloudModel.Account a = mBase;
        if (a == null) return;
        int text = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;

        content.addView(CloudUi.section(c, getString(R.string.projects_questions_behaviour)));
        LinearLayout antiGroup = CloudUi.group(c);
        final LinearLayout delays = new LinearLayout(c);
        delays.setOrientation(LinearLayout.VERTICAL);
        SwitchCompat anti = CloudUi.toggle(c, getString(R.string.projects_cloud_settings_anti_afk), mConfig.antiAfk, on -> {
            mConfig.antiAfk = on;
            delays.setVisibility(on ? View.VISIBLE : View.GONE);
            bar();
        });
        antiGroup.addView(anti);
        content.addView(antiGroup);
        content.addView(CloudUi.note(c, getString(R.string.projects_cloud_settings_anti_afk_help)));
        // "Aralık" in the same words as the site, never "Hareket": that is the movement block at the end.
        delays.addView(CloudRowSheet.label(c, getString(R.string.projects_cloud_settings_anti_afk_interval)));
        LinearLayout pair = new LinearLayout(c);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        CloudUi.Field least = CloudUi.field(c, getString(R.string.projects_cloud_settings_at_least), String.valueOf(mConfig.delayMin), null,
                InputType.TYPE_CLASS_NUMBER);
        watch(least.input, s -> {
            mConfig.delayMin = CloudRowSheet.number(s, -1);
            bar();
        });
        CloudUi.Field most = CloudUi.field(c, getString(R.string.projects_cloud_settings_at_most), String.valueOf(mConfig.delayMax), null,
                InputType.TYPE_CLASS_NUMBER);
        watch(most.input, s -> {
            mConfig.delayMax = CloudRowSheet.number(s, -1);
            bar();
        });
        least.unit(getString(R.string.projects_cloud_settings_seconds));
        most.unit(getString(R.string.projects_cloud_settings_seconds));
        pair.addView(least.view, CloudUi.weight(1f));
        pair.addView(most.view, CloudUi.weight(1f));
        delays.addView(pair, CloudUi.matchWrap());
        String antiIssue = issue("general", -1, "antiAfk");
        if (antiIssue != null) {
            TextView error = CloudRowSheet.error(c);
            CloudRowSheet.show(error, antiIssue);
            delays.addView(error);
            for (CloudEdit.Issue i : mIssues) {
                if (!i.field.equals("antiAfk")) continue;
                least.mark(CloudEdit.marksAntiAfk(i, mConfig.delayMin, mConfig.delayMax, false));
                most.mark(CloudEdit.marksAntiAfk(i, mConfig.delayMin, mConfig.delayMax, true));
            }
        }
        delays.setVisibility(mConfig.antiAfk ? View.VISIBLE : View.GONE);
        content.addView(delays, CloudUi.matchWrap());

        // CAFK-FEAT: the account's own inventory choice, while the service offers the inventory (it applies at the
        // account's next connection; nothing restarts for it).
        if (a.features.inventory()) {
            content.addView(CloudUi.gap(c, 16));
            LinearLayout invGroup = CloudUi.group(c);
            boolean shown = mConfig.inventory != null ? mConfig.inventory : a.features.inventoryOn;
            SwitchCompat inv = CloudUi.toggle(c, getString(R.string.projects_feat_inv_setting), shown, on -> {
                mConfig.inventory = on;
                bar();
            });
            invGroup.addView(inv);
            content.addView(invGroup);
            content.addView(CloudUi.note(c, getString(R.string.projects_feat_inv_private)));
        }

        // Movement: the account's own choice while the service and its machine have it (README "Movement switches").
        // With no slot free it cannot be turned on: the switch waits, with the reason. Saving restarts the account, as
        // every saved change does (nothing extra to say).
        final CloudModel.MovementFeatures move = a.features.movement;
        if (a.features.movementSwitch() && move != null) {
            content.addView(CloudUi.gap(c, 16));
            LinearLayout moveGroup = CloudUi.group(c);
            boolean shown = mConfig.movement != null ? mConfig.movement : move.on;
            boolean blocked = !move.on && move.slot != null && !shown;
            SwitchCompat sw = CloudUi.toggle(c, getString(R.string.projects_feat_movement), shown, on -> {
                mConfig.movement = on;
                bar();
            });
            sw.setEnabled(!blocked);
            // A switch that cannot be used dims with its title; the reason under it stays readable (SHEET-UX 33).
            if (blocked) sw.setAlpha(0.55f);
            moveGroup.addView(sw);
            content.addView(moveGroup);
            String moveIssue = issue("general", -1, "movement");
            if (moveIssue != null) {
                TextView error = CloudRowSheet.error(c);
                CloudRowSheet.show(error, moveIssue);
                content.addView(error);
            }
            content.addView(CloudUi.note(c, blocked ? gg.projects.mobile.cloud.movement.Movement.slot(c, move.slot, 1)
                    : getString(R.string.projects_feat_move_setting_line)));
        }

        content.addView(CloudUi.section(c, getString(R.string.projects_questions_repeat)));
        commands(content, Question.MORE);

        content.addView(CloudRowSheet.label(c, getString(R.string.projects_cloud_settings_lang)));
        content.addView(CloudUi.segmented(c, new CharSequence[]{getString(R.string.projects_language_turkish), getString(R.string.projects_language_english)}, "en".equals(mLang) ? 1 : 0, i -> {
            mLang = i == 1 ? "en" : "tr";
            bar();
        }));

        // "Oynadığınız Hesabın Adı": who a rule with "Yalnız Size Yanıt Versin" listens to.
        CloudUi.Field owner = CloudUi.field(c, getString(R.string.projects_cloud_settings_owner), mConfig.owner, null, text);
        owner.input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        owner.setHelp(getString(R.string.projects_cloud_settings_owner_help));
        owner.setError(issue("general", -1, "owner"));
        watch(owner.input, s -> {
            mConfig.owner = s.trim();
            bar();
        });
        content.addView(owner.view);

        CloudUi.Field name = CloudUi.field(c, getString(R.string.projects_cloud_settings_name), mName, null, text);
        name.input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        name.setError(issue("general", -1, "name"));
        watch(name.input, s -> {
            mName = s.trim();
            bar();
        });
        content.addView(name.view);
    }

    /**
     * Auto-fishing or auto-mining (README "Auto switches", "Auto settings"), in the site's words and order. The screen
     * keeps a mode's setting only while it differs from what is stored, and a save sends it whole. The account does one
     * job at a time, so the other mode's switch is made too, unseen: turning one on turns the other off in the same draft.
     */
    private void auto(LinearLayout content, Question question) {
        final Context c = ctx();
        final CloudModel.Account a = mBase;
        if (a == null) return;
        LinearLayout unseen = new LinearLayout(c);
        AutoSettingsBlock.Block fishingBlock = null;
        AutoSettingsBlock.Block miningBlock = null;
        CloudModel.AutoFeature fishing = a.features.fishing;
        if (fishing != null && fishing.mode) {
            AutoSettings.Fishing stored = a.config.fishing;
            fishingBlock = AutoSettingsBlock.fishing(question == Question.FISHING ? content : unseen, autoHost(), fishing,
                    stored != null && stored.enabled, fishingShown(a));
        }
        CloudModel.AutoFeature mining = a.features.mining;
        if (mining != null && mining.mode) {
            AutoSettings.Mining stored = a.config.mining;
            miningBlock = AutoSettingsBlock.mining(question == Question.MINING ? content : unseen, autoHost(), mining,
                    stored != null && stored.enabled, miningShown(a));
        }
        // One mode at a time per account (the service refuses the second): the two switches turn each other off.
        if (fishingBlock != null && miningBlock != null) AutoSettingsBlock.pair(fishingBlock, miningBlock);
        mFishingDrawn = fishingBlock != null;
        mMiningDrawn = miningBlock != null;
    }

    private boolean mNamesAsked;
    /** The latest blocks' wish for the game's names (a redraw while they load asks again: that one is answered). */
    @Nullable
    private Runnable mNamesReady;
    /** Which auto modes the account has a switch for (a mode off for the service has none). */
    private boolean mFishingDrawn;
    private boolean mMiningDrawn;

    /**
     * One mode at a time per account: the other mode's setting stored on while its switch is not offered here (off for
     * the service) goes off in the same save as this one's turning on, else the service refuses it ("other"); back as
     * stored when this one goes off again.
     */
    private void hiddenOther(String other, boolean on) {
        CloudModel.Account a = mBase;
        if (a == null) return;
        if (AutoSettings.MINING.equals(other)) {
            if (mMiningDrawn || a.features.mining == null || a.config.mining == null || !a.config.mining.enabled) return;
            AutoSettings.Mining off = a.config.mining.copy();
            off.enabled = false;
            mConfig.mining = on ? off : null;
        } else {
            if (mFishingDrawn || a.features.fishing == null || a.config.fishing == null || !a.config.fishing.enabled) return;
            AutoSettings.Fishing off = a.config.fishing.copy();
            off.enabled = false;
            mConfig.fishing = on ? off : null;
        }
    }

    /** The auto blocks' side of this screen: issues, item names, the limited servers page, and their changes. */
    private AutoSettingsBlock.Host autoHost() {
        return new AutoSettingsBlock.Host() {
            @Override
            public Context ctx() {
                return CloudSettingsFragment.this.ctx();
            }

            @Nullable
            @Override
            public String issue(String field) {
                return CloudSettingsFragment.this.issue("general", -1, field);
            }

            @Override
            public String itemName(String id) {
                return mService.itemName(accountId(), id, lang());
            }

            @Override
            public void openLimited() {
                mService.openSite(requireActivity(), gg.projects.mobile.cloud.auto.Auto.limitedPath(ctx()));
            }

            @Override
            public int onElsewhere(String mode) {
                int on = 0;
                for (CloudModel.Account other : mService.accounts()) {
                    if (other.id.equals(accountId()) || other.config == null) continue;
                    if (AutoSettings.FISHING.equals(mode) ? other.config.fishing != null && other.config.fishing.enabled
                            : other.config.mining != null && other.config.mining.enabled) on++;
                }
                return on;
            }

            @Override
            public void fishing(AutoSettings.Fishing edited) {
                if (mBase == null) return;
                AutoSettings.Fishing base = mBase.config.fishing != null ? mBase.config.fishing : AutoSettings.Fishing.defaults();
                mConfig.fishing = edited.same(base) ? null : edited;
                hiddenOther(AutoSettings.MINING, edited.enabled);
                bar();
            }

            @Override
            public void mining(AutoSettings.Mining edited) {
                if (mBase == null) return;
                AutoSettings.Mining base = mBase.config.mining != null ? mBase.config.mining : AutoSettings.Mining.defaults();
                mConfig.mining = edited.same(base) ? null : edited;
                hiddenOther(AutoSettings.FISHING, edited.enabled);
                bar();
            }

            @Override
            public void needNames(final Runnable ready) {
                CloudModel.Account a = mBase;
                if (a == null) return;
                String mc = a.version == null || "auto".equals(a.version) ? null : a.version;
                if (mService.cachedItemData(mc) != null) {
                    ready.run();
                    return;
                }
                mNamesReady = ready;
                if (mNamesAsked) return;
                mNamesAsked = true;
                mService.itemData(mc, new CloudService.Result<gg.projects.mobile.cloud.items.ItemData>() {
                    @Override
                    public void ok(gg.projects.mobile.cloud.items.ItemData value) {
                        Runnable latest = mNamesReady;
                        mNamesReady = null;
                        if (alive() && latest != null) latest.run();
                    }

                    @Override
                    public void failed(CloudProblem problem) {
                        mNamesAsked = false;
                    }
                });
            }
        };
    }

    /** A field-like row that opens a choice (the version list). */
    private View picker(Context c, String value, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.projects_input);
        row.setMinimumHeight(CloudUi.dp(c, 52));
        row.setPadding(CloudUi.dp(c, 14), 0, CloudUi.dp(c, 10), 0);
        row.setClickable(true);
        row.setFocusable(true);
        TextView text = CloudUi.text(c, value, 16, R.color.projects_bone_100, false);
        row.addView(text, CloudUi.weight(1f));
        ImageView caret = new ImageView(c);
        caret.setImageResource(R.drawable.projects_ic_caret_down_bold);
        caret.setImageTintList(ColorStateList.valueOf(CloudUi.color(c, R.color.projects_ash_300)));
        caret.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(caret, new LinearLayout.LayoutParams(CloudUi.dp(c, 18), CloudUi.dp(c, 18)));
        row.setOnClickListener(click);
        row.setContentDescription(getString(R.string.projects_cloud_settings_version) + ", " + value);
        Press.attach(row, Press.Style.ROW);
        LinearLayout.LayoutParams lp = CloudUi.matchWrap();
        lp.leftMargin = CloudUi.dp(c, 8);
        lp.rightMargin = CloudUi.dp(c, 8);
        lp.topMargin = CloudUi.dp(c, 4);
        row.setLayoutParams(lp);
        return row;
    }

    private String versionLabel(String value) {
        if ("auto".equals(value)) return getString(R.string.projects_cloud_settings_version_auto);
        if (mVersions != null) for (CloudModel.Version v : mVersions.versions) if (v.value.equals(value)) return v.label;
        return value;
    }

    /** The version list with a search, the recommended one marked. */
    private void versions() {
        final Context c = ctx();
        if (mVersions == null) {
            mService.versions(new CloudService.Result<CloudModel.Versions>() {
                @Override
                public void ok(CloudModel.Versions value) {
                    mVersions = value;
                    if (alive()) versions();
                }

                @Override
                public void failed(CloudProblem problem) {
                    if (alive()) problem(problem, null);
                }
            });
            return;
        }
        final CloudModel.Versions all = mVersions;
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(CloudUi.dp(c, 16), 0, CloudUi.dp(c, 16), CloudUi.dp(c, 12));
        TextView title = CloudUi.text(c, getString(R.string.projects_cloud_settings_version), 18, R.color.projects_bone_100, true);
        title.setPadding(CloudUi.dp(c, 8), 0, CloudUi.dp(c, 8), CloudUi.dp(c, 4));
        root.addView(title);
        final EditText search = new EditText(c);
        search.setBackgroundResource(R.drawable.projects_input);
        search.setHint(getString(R.string.projects_cloud_settings_version_search));
        search.setHintTextColor(CloudUi.color(c, R.color.projects_ash_400));
        search.setTextColor(CloudUi.color(c, R.color.projects_bone_100));
        search.setTypeface(CloudUi.font(c, R.font.figtree_regular));
        search.setSingleLine(true);
        search.setMinHeight(CloudUi.dp(c, 48));
        search.setPadding(CloudUi.dp(c, 14), 0, CloudUi.dp(c, 14), 0);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams searchLp = CloudUi.matchWrap();
        searchLp.topMargin = CloudUi.dp(c, 6);
        searchLp.bottomMargin = CloudUi.dp(c, 6);
        root.addView(search, searchLp);
        ScrollView scroll = new ScrollView(c);
        final LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, CloudUi.dp(c, 340)));
        final BottomPanel panel = BottomPanel.of(c, root, 0.85f);
        final Runnable fill = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
                List<String[]> rows = new ArrayList<>();
                String auto = getString(R.string.projects_cloud_settings_version_auto);
                if (q.isEmpty() || auto.toLowerCase(Locale.ROOT).contains(q)) rows.add(new String[]{"auto", auto});
                for (CloudModel.Version v : all.versions) {
                    if (q.isEmpty() || v.label.toLowerCase(Locale.ROOT).contains(q) || v.value.contains(q)) rows.add(new String[]{v.value, v.label});
                }
                if (rows.isEmpty()) {
                    list.addView(CloudUi.note(c, getString(R.string.projects_cloud_settings_version_none)));
                    return;
                }
                for (final String[] r : rows) {
                    LinearLayout row = new LinearLayout(c);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(CloudUi.dp(c, 48));
                    row.setPadding(CloudUi.dp(c, 8), 0, CloudUi.dp(c, 8), 0);
                    row.setBackgroundResource(R.drawable.projects_row_ripple);
                    row.setClickable(true);
                    row.setFocusable(true);
                    boolean chosen = r[0].equals(mVersion);
                    TextView label = CloudUi.text(c, r[1], 15, chosen ? R.color.projects_gold_300 : R.color.projects_bone_100, chosen);
                    row.addView(label, CloudUi.weight(1f));
                    if (r[0].equals(all.recommended)) {
                        row.addView(CloudUi.text(c, getString(R.string.projects_cloud_settings_recommended), 13, R.color.projects_ash_400, false));
                    }
                    row.setOnClickListener(v -> {
                        Haptics.tick(v);
                        mVersion = r[0];
                        panel.dismiss();
                        draw();
                        bar();
                    });
                    Press.attach(row, Press.Style.ROW);
                    list.addView(row, CloudUi.matchWrap());
                }
            }
        };
        watch(search, s -> fill.run());
        fill.run();
        panel.show();
    }

    /** The commands one question holds, each by its place in the account's whole list. */
    private void commands(LinearLayout content, final Question question) {
        final Context c = ctx();
        CloudModel.Limits limits = mService.limits();
        Set<String> login = login();
        boolean room = mConfig.commands.size() < limits.maxCommandRows;
        if (question != Question.MORE) content.addView(CloudUi.gap(c, 8));
        // The count is said only when it stops the player (all questions share it).
        if (!room) content.addView(CloudUi.note(c, getString(R.string.projects_cloud_command_count, mConfig.commands.size(), limits.maxCommandRows)));
        // Adding is the list's last row (a floating link under it sat at uneven gaps).
        CloudUi.Row add = CloudUi.addRow(c, getString(question == Question.LOGIN ? R.string.projects_questions_login_add
                : R.string.projects_cloud_command_add), v -> CloudRowSheet.command(this, -1, question));
        CloudUi.enable(add, room);
        if (CloudQuestions.held(question, mConfig, login).isEmpty()) {
            if (question == Question.LOGIN) {
                content.addView(CloudUi.note(c, getString(R.string.projects_questions_login_empty)));
            } else if (question == Question.JOIN) {
                content.addView(CloudUi.empty(c, gg.projects.mobile.ui.PixelSprites.Sprite.LOGS, getString(R.string.projects_cloud_command_empty)));
            }
            LinearLayout only = CloudUi.group(c);
            only.addView(add.view);
            content.addView(only);
        } else {
            LinearLayout group = CloudUi.group(c);
            List<View> rows = new ArrayList<>();
            for (int i = 0; i < mConfig.commands.size(); i++) {
                final int index = i;
                CloudEdit.Command cmd = mConfig.commands.get(i);
                if (CloudQuestions.of(cmd, login) != question) continue;
                CloudUi.Row row = CloudUi.row(c, cmd.words.secretKind() ? R.drawable.projects_ic_lock_line : R.drawable.projects_ic_terminal,
                        preview(cmd.words), v -> CloudRowSheet.command(this, index, question));
                row.title.setSingleLine(true);
                row.title.setEllipsize(TextUtils.TruncateAt.END);
                String problem = issue("commands", i, null);
                if (problem == null && cmd.words.kind == CloudEdit.Words.Kind.SEALED && serverDirty()) {
                    problem = getString(R.string.projects_cloud_secret_reseal);
                }
                if (problem != null) row.setLine(problem, R.color.projects_flare_400);
                else if (cmd.paused) row.setLine(getString(R.string.projects_cloud_mod_paused_row), R.color.projects_flare_400);
                // MOB-POLISH: an unused row says so in words too, not only dimmed (the account's "Kapalı").
                else if (!cmd.enabled) row.setLine(offLine(trigger(cmd)), R.color.projects_ash_400);
                else row.setLine(trigger(cmd), R.color.projects_ash_400);
                if (!cmd.enabled) row.view.setAlpha(0.55f);
                rows.add(contentIssue("commands", i) != null && !cmd.words.secretKind() ? withReport(row, cmd.words.text) : row.view);
            }
            rows.add(add.view);
            CloudUi.fill(group, rows);
            content.addView(group);
        }
    }

    private void replies(LinearLayout content) {
        final Context c = ctx();
        CloudModel.Limits limits = mService.limits();
        content.addView(CloudUi.gap(c, 8));
        // CAFK-FEAT: console kinds came on but these rules still match the old way until the settings are saved once.
        if (mBase != null && mBase.features.legacyRules) {
            LinearLayout notice = CloudUi.notice(c, R.drawable.projects_ic_warning_circle, R.color.projects_caution_300, getString(R.string.projects_feat_legacy_rules));
            Button now = CloudUi.textButton(c, getString(R.string.projects_feat_legacy_save), v -> saveConfig(true));
            now.setEnabled(!mSaving);
            // MOB-POLISH: the action inside its notice, under the words (a second look: "Şimdi kaydet" floated
            // outside the panel); its words line up with the notice's.
            View words = notice.getChildAt(1);
            notice.removeViewAt(1);
            LinearLayout column = new LinearLayout(c);
            column.setOrientation(LinearLayout.VERTICAL);
            column.addView(words, CloudUi.matchWrap());
            LinearLayout.LayoutParams nowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nowLp.setMarginStart(-CloudUi.dp(c, 12));
            nowLp.topMargin = CloudUi.dp(c, 2);
            nowLp.bottomMargin = -CloudUi.dp(c, 8);
            column.addView(now, nowLp);
            LinearLayout.LayoutParams columnLp = CloudUi.weight(1f);
            columnLp.setMarginStart(CloudUi.dp(c, 12));
            notice.addView(column, columnLp);
            content.addView(notice);
        }
        boolean room = mConfig.rules.size() < limits.maxRules;
        if (!room) content.addView(CloudUi.note(c, getString(R.string.projects_cloud_rule_count, mConfig.rules.size(), limits.maxRules)));
        CloudUi.Row add = CloudUi.addRow(c, getString(R.string.projects_cloud_rule_add), v -> CloudRowSheet.rule(this, -1));
        CloudUi.enable(add, room);
        if (mConfig.rules.isEmpty()) {
            content.addView(CloudUi.empty(c, gg.projects.mobile.ui.PixelSprites.Sprite.CHAT, getString(R.string.projects_cloud_rule_empty)));
            LinearLayout only = CloudUi.group(c);
            only.addView(add.view);
            content.addView(only);
        } else {
            LinearLayout group = CloudUi.group(c);
            List<View> rows = new ArrayList<>();
            for (int i = 0; i < mConfig.rules.size(); i++) {
                final int index = i;
                CloudEdit.Rule rule = mConfig.rules.get(i);
                CloudUi.Row row = CloudUi.row(c, rule.reply.secretKind() ? R.drawable.projects_ic_lock_line : R.drawable.projects_ic_chat,
                        preview(rule.reply), v -> CloudRowSheet.rule(this, index));
                // A plain reply's placeholders by name, as in its sheet (the account's switch on).
                if (!rule.reply.secretKind() && mBase != null && mService.checks(mBase).placeholders) {
                    row.title.setText(TokenEditText.chipped(c, preview(rule.reply), part -> part == 0
                            ? getString(R.string.projects_feat_ph_sender) : getString(R.string.projects_feat_ph_part, part)));
                }
                row.title.setSingleLine(true);
                row.title.setEllipsize(TextUtils.TruncateAt.END);
                String problem = issue("rules", i, null);
                if (problem == null && rule.reply.kind == CloudEdit.Words.Kind.SEALED && serverDirty()) {
                    problem = getString(R.string.projects_cloud_secret_reseal);
                }
                if (problem != null) row.setLine(problem, R.color.projects_flare_400);
                else if (rule.paused) row.setLine(getString(R.string.projects_cloud_mod_paused_row), R.color.projects_flare_400);
                else if (CloudEdit.placeholderIssue(rule, i, mService.checks(mBase)) != null) {
                    // A reply stored before the switch came on that the save rules refuse: the machine leaves it out.
                    // Quiet, after the info mark, as the launcher's line (gold is never a sentence).
                    row.setLine(getString(R.string.projects_feat_rule_not_sent), R.color.projects_ash_300);
                    lineMark(row, R.drawable.projects_ic_info, R.color.projects_ash_400);
                }
                else if (!rule.enabled) row.setLine(offLine(getString(R.string.projects_cloud_rule_line, rule.pattern,
                        CloudWords.span(c, rule.cooldown))), R.color.projects_ash_400);
                else row.setLine(getString(R.string.projects_cloud_rule_line, rule.pattern, CloudWords.span(c, rule.cooldown)), R.color.projects_ash_400);
                if (!rule.enabled) row.view.setAlpha(0.55f);
                CloudEdit.Issue refused = contentIssue("rules", i);
                rows.add(refused != null && !"match".equals(refused.field) && !rule.reply.secretKind()
                        ? withReport(row, rule.reply.text) : row.view);
            }
            rows.add(add.view);
            CloudUi.fill(group, rows);
            content.addView(group);
        }
        readyRules(content, room);
    }

    /** The two rules players set up most: one press adds the first; the second asks for the password first (a hidden reply). */
    private void readyRules(LinearLayout content, boolean room) {
        final Context c = ctx();
        String away = getString(R.string.projects_questions_away_match);
        String password = getString(R.string.projects_questions_password_match);
        boolean hasAway = CloudQuestions.answers(mConfig, away);
        boolean hasPassword = CloudQuestions.answers(mConfig, password);
        if (!room && !hasAway && !hasPassword) return;
        content.addView(CloudUi.section(c, getString(R.string.projects_questions_ready)));
        List<View> rows = new ArrayList<>();
        rows.add(QuestionRow.offer(c, "minecraft:paper", R.drawable.projects_ic_chat, getString(R.string.projects_questions_away_title),
                getString(R.string.projects_questions_away_line), getString(hasAway ? R.string.projects_questions_added : R.string.projects_questions_add),
                hasAway || !room ? null : v -> {
                    CloudEdit.Rule rule = CloudRowSheet.newRule(this);
                    rule.pattern = away;
                    rule.reply = CloudEdit.Words.plain(getString(R.string.projects_questions_away_text));
                    mConfig.rules.add(rule);
                    Haptics.confirm(v);
                    changed();
                }));
        rows.add(QuestionRow.offer(c, Question.LOGIN.item, icon(Question.LOGIN), getString(R.string.projects_questions_password_title),
                getString(R.string.projects_questions_password_line),
                getString(hasPassword ? R.string.projects_questions_added : R.string.projects_questions_add),
                hasPassword || !room ? null : v -> {
                    CloudEdit.Rule rule = CloudRowSheet.newRule(this);
                    rule.pattern = password;
                    rule.from = "server";
                    rule.reply = CloudEdit.Words.secret("");
                    CloudRowSheet.rule(this, -1, rule);
                }));
        content.addView(QuestionRow.group(c, rows));
    }

    private static String preview(CloudEdit.Words w) {
        return CloudQuestions.shown(w);
    }

    /**
     * MOB-POLISH: a command or rule turned off says so before its usual line ('Kapalı' then 'Her girişte, 2 sn sonra'),
     * the word a step brighter, apart by a gap (no middle dot in UI text).
     */
    private CharSequence offLine(CharSequence usual) {
        return gg.projects.mobile.ui.Apart.of(ctx(), getString(R.string.projects_cloud_row_off), R.color.projects_ash_300, usual, gg.projects.mobile.ui.Apart.OWN);
    }

    private String trigger(CloudEdit.Command cmd) {
        Context c = ctx();
        switch (cmd.on) {
            case "start": return getString(R.string.projects_cloud_trigger_start_short, cmd.delay);
            case "reconnect": return getString(R.string.projects_cloud_trigger_reconnect_short, cmd.delay);
            case "interval": return CloudWords.every(c, cmd.everyMin, cmd.everyMax);
            case "daily": return getString(R.string.projects_cloud_trigger_daily_short, TextUtils.join(", ", cmd.at));
            default: return getString(R.string.projects_cloud_trigger_join_short, cmd.delay);
        }
    }

    // ---- the bar and saving ----

    private void bar() {
        if (mBar == null || mBase == null) return;
        boolean dirty = dirty();
        // Back closes the open question first, then asks about unsaved changes.
        holdBack(dirty || mOpen != null);
        // Only the inventory choice changed: it applies at the next connection, nothing restarts (CAFK-FEAT).
        boolean general = mName.equals(mBase.name) && !serverDirty() && mVersion.equals(mBase.version == null ? "auto" : mBase.version)
                && mLang.equals("en".equals(mBase.lang) ? "en" : "tr");
        boolean onlyInventory = general && mConfig.onlyInventoryDiffers(mOriginal);
        // Only an auto mode's parts changed, not whether it is on: the running client takes them without a reconnect.
        boolean onlyAutoParts = general && mConfig.onlyAutoPartsDiffer(mOriginal, mBase.config);
        mBar.setSaveLabel(stoppedOnPassword() ? getString(R.string.projects_cloud_settings_save_start) : null);
        // Marked fields (a refused or unchecked save): the bar's own line says to fix them first, covering nothing.
        mBar.set(dirty || mSaving, mSaving, getString(!mIssues.isEmpty() ? R.string.projects_cloud_settings_fix_first
                : onlyInventory ? R.string.projects_feat_inv_setting_note
                : CloudStatus.inGame(mBase) && !onlyAutoParts ? R.string.projects_cloud_settings_restart_note : R.string.projects_cloud_settings_dirty));
    }

    private void save() {
        saveConfig(false);
    }

    /** Saves the screen's changes; {@code force} sends the settings even unchanged ("Şimdi kaydet" for old matching). */
    private void saveConfig(boolean force) {
        final CloudModel.Account base = mBase;
        if (base == null || mSaving) return;
        Context c = ctx();
        List<CloudEdit.Issue> issues = new ArrayList<>(CloudEdit.validate(mConfig, mService.limits(), mService.checks(base)));
        if (!CloudEdit.isGameName(mName)) issues.add(new CloudEdit.Issue("general", -1, "name", "format"));
        boolean serverDirty = serverDirty();
        if (serverDirty) {
            CloudServer.Host host = CloudServer.normalizeHost(mHost);
            if (host.value == null) {
                issues.add(new CloudEdit.Issue("general", -1, "server",
                        host.problem == CloudServer.Problem.DOT ? "dot" : host.problem == CloudServer.Problem.PRIVATE ? "private" : "format"));
            }
            int port = portValue();
            if (!mPort.trim().isEmpty() && (port < 1 || port > 65535)) {
                issues.add(new CloudEdit.Issue("general", -1, "port", "portRange"));
            } else if (CloudServer.checkPort(port) != null) {
                issues.add(new CloudEdit.Issue("general", -1, "port", "port"));
            }
        }
        if (!issues.isEmpty()) {
            showIssues(issues);
            return;
        }
        mSaving = true;
        mIssues.clear();
        bar();
        String name = mName.equals(base.name) ? null : mName;
        String hostTyped = serverDirty ? mHost.trim() : null;
        String version = mVersion.equals(base.version == null ? "auto" : base.version) ? null : mVersion;
        String lang = mLang.equals("en".equals(base.lang) ? "en" : "tr") ? null : mLang;
        CloudEdit.Config config = mConfig.same(mOriginal) && !force ? null : mConfig;
        final boolean startAfter = stoppedOnPassword();
        mService.save(base, name, hostTyped, portValue(), version, lang, config, new CloudService.Result<CloudService.SaveOutcome>() {
            @Override
            public void ok(CloudService.SaveOutcome outcome) {
                mSaving = false;
                if (!alive()) return;
                if (outcome.saved != null) {
                    Haptics.confirm(saveButton());
                    if (startAfter) startAfterSave(outcome.saved);
                    else toast(getString(R.string.projects_cloud_settings_saved, outcome.saved.name));
                    begin(outcome.saved);
                } else if (outcome.conflict != null) {
                    mConflict = outcome.conflict;
                    draw();
                    bar();
                } else {
                    showIssues(outcome.issues);
                }
            }

            @Override
            public void failed(CloudProblem problem) {
                mSaving = false;
                if (!alive()) return;
                bar();
                problem(problem, saveButton());
            }
        });
    }

    /** "Kaydet ve başlat": the corrected login goes out once, the start the account page no longer offers. */
    private void startAfterSave(final CloudModel.Account saved) {
        mService.start(saved.id, new CloudService.Result<CloudModel.Account>() {
            @Override
            public void ok(CloudModel.Account value) {
                if (alive()) toast(getString(R.string.projects_cloud_settings_saved_starting, value.name));
            }

            @Override
            public void failed(CloudProblem problem) {
                if (!alive()) return;
                toast(getString(R.string.projects_cloud_settings_saved, saved.name));
                problem(problem, saveButton());
            }
        });
    }

    private void showIssues(List<CloudEdit.Issue> issues) {
        mIssues.clear();
        mIssues.addAll(issues);
        // The first marked question opens; one that is open and marked itself stays.
        Set<String> login = login();
        boolean moved = !issues.isEmpty() && (mOpen == null || !refused(mOpen, login));
        if (moved && mOpen == null && mScroll != null) mListScroll = mScroll.getScrollY();
        if (moved) mOpen = CloudQuestions.of(issues.get(0), mConfig, login);
        head();
        draw();
        bar();
        // Another question opened: from its top, as go() opens one.
        final ScrollView scroll = mScroll;
        if (moved && scroll != null) {
            scroll.scrollTo(0, 0);
            scroll.post(() -> scroll.scrollTo(0, 0));
        }
        Haptics.reject(saveButton());
        // No app-wide message here: it covered "Vazgeç" and "Kaydet". The marked fields say what is wrong and the bar's own
        // line says to fix them (bar()).
    }

    @Nullable
    private View saveButton() {
        return mBar == null ? null : mBar.saveButton();
    }

    @Override
    protected void onBack() {
        if (mOpen != null) {
            go(null);
            return;
        }
        if (!dirty()) {
            leaveNow();
            return;
        }
        new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.projects_cloud_discard_title)
                .setMessage(R.string.projects_cloud_discard_body)
                .setPositiveButton(R.string.projects_cloud_discard_confirm, (d, w) -> leaveNow())
                .setNegativeButton(R.string.projects_cloud_discard_keep, null)
                .show();
    }

    // ---- CloudRowSheet.Host ----

    @Override
    public Context context() {
        return requireContext();
    }

    @Override
    public CloudEdit.Config config() {
        return mConfig;
    }

    @Override
    public CloudModel.Limits limits() {
        return mService.limits();
    }

    @Override
    public boolean serverChanged() {
        return serverDirty();
    }

    @Override
    public CloudEdit.Checks checks() {
        return mService.checks(mBase != null ? mBase : account());
    }

    @Override
    public void reveal(String rowId, final CloudService.Result<String> result) {
        if (mBase == null) return;
        mService.reveal(mBase.id, rowId, new CloudService.Result<String>() {
            @Override
            public void ok(String value) {
                if (alive()) result.ok(value);
            }

            @Override
            public void failed(CloudProblem problem) {
                if (alive()) result.failed(problem);
            }
        });
    }

    @Override
    public void changed() {
        mIssues.clear();
        draw();
        bar();
    }
}
