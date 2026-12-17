package gg.projects.mobile.social.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.FragmentActivity;

import net.kdt.pojavlaunch.R;

import java.util.List;

import gg.projects.mobile.ProjectsContent;
import gg.projects.mobile.content.LauncherConfig;
import gg.projects.mobile.content.Snapshot;
import gg.projects.mobile.social.IdentityDays;
import gg.projects.mobile.social.MergeCard;
import gg.projects.mobile.social.MergeOffer;
import gg.projects.mobile.social.SocialService;
import gg.projects.mobile.ui.AppDates;
import gg.projects.mobile.ui.ChamferDrawable;
import gg.projects.mobile.ui.Press;
import gg.projects.mobile.ui.ProjectsUi;

/**
 * HESAP-KURTARMA: where the link buttons stood in "Bağlı Hesaplar", the account a refused way in belongs to: its face,
 * name, dates and ways in. A merge the player may make lists what moves here under "Hesapları Birleştirin" (asked once
 * more: it cannot be undone); otherwise it says why, with the steps or the support channel. The desktop's card.
 */
final class MergeCardView {
    private MergeCardView() {}

    static View build(final FragmentActivity activity, final SocialService service, final MergeOffer offer) {
        MergeCard card = service.mergeCard();
        String provider = card.provider();
        String named = SocialService.providerName(provider);
        LinearLayout panel = column(activity);
        panel.setBackgroundResource(R.drawable.projects_social_section_background);
        panel.setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 12));

        TextView lead = line(activity, activity.getString(R.string.projects_merge_lead, named), 14, R.color.projects_bone_100);
        lead.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(lead);
        panel.addView(account(activity, offer), below(activity, 12));
        if (card.busy()) panel.addView(merging(activity), below(activity, 14));
        else if (offer.allowed) allowed(activity, service, panel, offer, named);
        else refused(activity, service, panel, offer, provider);

        LinearLayout.LayoutParams lp = below(activity, 6);
        lp.bottomMargin = dp(activity, 4);
        panel.setLayoutParams(lp);
        return panel;
    }

    /** The other account: its face, its name and handle, when it was opened and last used, how it is signed in to. */
    private static View account(Context context, MergeOffer offer) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        AvatarView face = new AvatarView(context);
        face.setCentered(true);
        face.setProfile(offer.face());
        face.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(face, new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)));

        LinearLayout words = column(context);
        TextView name = line(context, offer.name, 15, R.color.projects_bone_100);
        semibold(name);
        words.addView(name);
        if (offer.username != null && !offer.username.equals(offer.name)) {
            words.addView(line(context, "@" + offer.username, 13, R.color.projects_ash_400));
        }
        boolean turkish = AppDates.turkish(context);
        long now = System.currentTimeMillis();
        String created = IdentityDays.linkedDay(turkish, offer.createdOn, now);
        if (created != null) words.addView(line(context, context.getString(R.string.projects_merge_created, created), 13, R.color.projects_ash_400));
        String seen = IdentityDays.linkedDay(turkish, offer.lastSeenOn, now);
        if (seen != null) words.addView(line(context, context.getString(R.string.projects_merge_last_seen, seen), 13, R.color.projects_ash_400));
        if (!offer.ways.isEmpty()) {
            words.addView(line(context, context.getString(R.string.projects_merge_ways, waysLine(context, offer.ways)), 13, R.color.projects_ash_400));
        }
        LinearLayout.LayoutParams wordsLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wordsLp.setMarginStart(dp(context, 12));
        row.addView(words, wordsLp);
        return row;
    }

    /** "Discord ve Microsoft" (the service knows no third way in). */
    private static String waysLine(Context context, List<String> ways) {
        String first = SocialService.providerName(ways.get(0));
        return ways.size() == 1 ? first : context.getString(R.string.projects_merge_two, first, SocialService.providerName(ways.get(1)));
    }

    private static void allowed(final FragmentActivity activity, final SocialService service, LinearLayout panel,
                                final MergeOffer offer, String named) {
        TextView title = line(activity, activity.getString(R.string.projects_merge_brings), 13, R.color.projects_ash_300);
        semibold(title);
        panel.addView(title, below(activity, 14));
        panel.addView(line(activity, activity.getString(R.string.projects_merge_brings_way, named), 14, R.color.projects_bone_100), below(activity, 2));
        MergeOffer.Brings brings = offer.brings;
        if (brings != null) {
            count(panel, R.plurals.projects_merge_brings_friends, brings.friends);
            count(panel, R.plurals.projects_merge_brings_crews, brings.crews);
            count(panel, R.plurals.projects_merge_brings_badges, brings.badges);
            if (brings.minecraft) panel.addView(line(activity, activity.getString(R.string.projects_merge_brings_minecraft), 14, R.color.projects_bone_100));
        }
        buttons(activity, panel,
                button(activity, activity.getString(R.string.projects_merge_action), true, v -> SocialUi.confirm(activity,
                        activity.getString(R.string.projects_merge_confirm_title),
                        activity.getString(R.string.projects_merge_confirm_body, offer.name),
                        activity.getString(R.string.projects_merge_action), service::mergeAccounts)),
                button(activity, activity.getString(R.string.projects_social_cancel), false, v -> service.dismissMerge()));
    }

    private static void count(LinearLayout panel, int plural, int count) {
        if (count <= 0) return;
        Context context = panel.getContext();
        panel.addView(line(context, context.getResources().getQuantityString(plural, count, count), 14, R.color.projects_bone_100));
    }

    private static void refused(final FragmentActivity activity, final SocialService service, LinearLayout panel,
                                MergeOffer offer, String provider) {
        String named = SocialService.providerName(provider);
        if (offer.why == MergeOffer.Why.OTHER_WAYS) {
            // Proving one way in is not owning the account: the player takes this one off there, then links it here.
            String way = offer.otherWay(provider);
            String other = way == null ? null : SocialService.providerName(way);
            panel.addView(line(activity, other == null ? activity.getString(R.string.projects_merge_other_ways_any, named)
                    : activity.getString(R.string.projects_merge_other_ways, other, named), 14, R.color.projects_bone_100), below(activity, 14));
            String[] steps = {
                    other == null ? activity.getString(R.string.projects_merge_step_sign_in_any)
                            : activity.getString(R.string.projects_merge_step_sign_in, other),
                    activity.getString(R.string.projects_merge_step_remove, named),
                    activity.getString(R.string.projects_merge_step_link, named)};
            for (int i = 0; i < steps.length; i++) panel.addView(step(activity, i + 1, steps[i]), below(activity, i == 0 ? 8 : 4));
            panel.addView(line(activity, activity.getString(R.string.projects_merge_other_ways_help), 13, R.color.projects_ash_400), below(activity, 8));
        } else {
            panel.addView(line(activity, activity.getString(offer.why == MergeOffer.Why.RESTRICTED ? R.string.projects_merge_restricted
                    : R.string.projects_merge_staff), 14, R.color.projects_bone_100), below(activity, 14));
        }
        Snapshot snapshot = ProjectsContent.current();
        final String support = LauncherConfig.supportUrl(snapshot == null ? null : snapshot.config);
        buttons(activity, panel,
                button(activity, activity.getString(LauncherConfig.isDiscord(support) ? R.string.projects_merge_support_discord
                        : R.string.projects_merge_support_page), true, v -> ProjectsUi.openUrl(activity, support)),
                button(activity, activity.getString(R.string.projects_merge_ok), false, v -> service.dismissMerge()));
    }

    /** "1." in the steps' own column, the words beside it. */
    private static View step(Context context, int number, String words) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView order = line(context, number + ".", 14, R.color.projects_ash_400);
        row.addView(order, new LinearLayout.LayoutParams(dp(context, 20), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(line(context, words, 14, R.color.projects_bone_100), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private static View merging(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 44));
        ProgressBar progress = new ProgressBar(context);
        progress.setIndeterminateTintList(ContextCompat.getColorStateList(context, R.color.projects_gold_400));
        row.addView(progress, new LinearLayout.LayoutParams(dp(context, 22), dp(context, 22)));
        TextView words = line(context, context.getString(R.string.projects_merge_merging), 14, R.color.projects_bone_100);
        words.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(context, 12));
        row.addView(words, lp);
        return row;
    }

    /** The two actions in a row, under each other where they do not fit. */
    private static void buttons(Context context, LinearLayout panel, View first, View second) {
        WrapLayout row = new WrapLayout(context);
        row.setGap(dp(context, 8));
        row.addView(first);
        row.addView(second);
        panel.addView(row, below(context, 14));
    }

    private static Button button(Context context, String words, boolean outlined, View.OnClickListener listener) {
        Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
        button.setText(words);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(ContextCompat.getColor(context, outlined ? R.color.projects_bone_100 : R.color.projects_ash_300));
        semibold(button);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 44));
        button.setMinimumHeight(dp(context, 44));
        Drawable shape = outlined ? ChamferDrawable.outlined(context) : null;
        if (shape != null) button.setBackground(shape);
        else button.setBackgroundResource(R.drawable.projects_row_ripple);
        button.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        Press.attach(button, Press.Style.BUTTON);
        button.setOnClickListener(listener);
        return button;
    }

    private static TextView line(Context context, @Nullable String words, int sp, int color) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setTextSize(sp);
        view.setTextColor(ContextCompat.getColor(context, color));
        return view;
    }

    private static void semibold(TextView view) {
        try {
            view.setTypeface(ResourcesCompat.getFont(view.getContext(), R.font.figtree_semibold));
        } catch (RuntimeException ignored) {
            // The theme's font.
        }
    }

    private static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private static LinearLayout.LayoutParams below(Context context, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, top);
        return lp;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
