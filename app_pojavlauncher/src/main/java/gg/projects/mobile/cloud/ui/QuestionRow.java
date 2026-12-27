package gg.projects.mobile.cloud.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.R;

import java.util.List;

import gg.projects.mobile.cloud.CloudQuestions;
import gg.projects.mobile.ui.Press;

/**
 * One of the settings' questions as a row (PHONE-059; the site's {@code QuestionRow}): its item, the question, and its
 * answer as the settings stand. A gold dot says it holds unsaved changes, a red mark that something in it must be fixed.
 */
final class QuestionRow {
    private static final float TILE = 44;
    private static final float START = 14;
    private static final float GAP = 14;

    private QuestionRow() {}

    static View of(Context c, String item, @DrawableRes int icon, CharSequence question, CharSequence answer, boolean changed, boolean marked,
                   View.OnClickListener click) {
        LinearLayout row = shell(c, item, icon);
        LinearLayout texts = texts(c, row);
        texts.addView(CloudUi.text(c, question, 16, R.color.projects_bone_100, true), CloudUi.matchWrap());
        TextView line = CloudUi.text(c, CloudQuestions.unbroken(answer.toString()), 14, R.color.projects_ash_300, false);
        line.setMaxLines(3);
        line.setEllipsize(TextUtils.TruncateAt.END);
        line.setLineSpacing(0, 1.1f);
        line.setPadding(0, CloudUi.dp(c, 2), 0, 0);
        texts.addView(line, CloudUi.matchWrap());
        if (marked || changed) {
            View mark;
            int size;
            if (marked) {
                ImageView warning = new ImageView(c);
                warning.setImageDrawable(CloudUi.tinted(c, R.drawable.projects_ic_warning_circle, R.color.projects_flare_400, 16));
                mark = warning;
                size = CloudUi.dp(c, 16);
            } else {
                mark = new View(c);
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(CloudUi.color(c, R.color.projects_gold_400));
                mark.setBackground(dot);
                size = CloudUi.dp(c, 7);
            }
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(size, size);
            markLp.setMarginStart(CloudUi.dp(c, 8));
            row.addView(mark, markLp);
        }
        ImageView caret = new ImageView(c);
        caret.setImageResource(R.drawable.projects_ic_caret_right);
        caret.setImageTintList(ColorStateList.valueOf(CloudUi.color(c, R.color.projects_ash_400)));
        caret.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams caretLp = new LinearLayout.LayoutParams(CloudUi.dp(c, 20), CloudUi.dp(c, 20));
        caretLp.setMarginStart(CloudUi.dp(c, 8));
        row.addView(caret, caretLp);
        row.setBackgroundResource(R.drawable.projects_row_ripple);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(click);
        String state = marked ? c.getString(R.string.projects_questions_marked) : changed ? c.getString(R.string.projects_questions_unsaved) : null;
        row.setContentDescription(question + (question.toString().endsWith("?") ? " " : ". ") + answer + (state == null ? "" : ". " + state));
        Press.attach(row, Press.Style.ROW);
        return row;
    }

    /** A ready-made choice with its own button (a rule to add); {@code click} null: already there, {@code button} says so. */
    static View offer(Context c, String item, @DrawableRes int icon, CharSequence title, CharSequence line, CharSequence button,
                      @Nullable View.OnClickListener click) {
        LinearLayout row = shell(c, item, icon);
        LinearLayout texts = texts(c, row);
        texts.addView(CloudUi.text(c, title, 15, R.color.projects_bone_100, true), CloudUi.matchWrap());
        TextView words = CloudUi.text(c, line, 13.5f, R.color.projects_ash_400, false);
        words.setPadding(0, CloudUi.dp(c, 2), 0, 0);
        texts.addView(words, CloudUi.matchWrap());
        View act;
        if (click == null) {
            act = CloudUi.text(c, button, 14, R.color.projects_ash_400, false);
        } else {
            act = CloudUi.button(c, button, false, click);
            // Two of these stand under each other: each says what it adds.
            act.setContentDescription(button + ". " + title);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(CloudUi.dp(c, 12));
        row.addView(act, lp);
        return row;
    }

    private static LinearLayout shell(Context c, String item, @DrawableRes int icon) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(CloudUi.dp(c, 72));
        row.setPaddingRelative(CloudUi.dp(c, START), CloudUi.dp(c, 12), CloudUi.dp(c, 12), CloudUi.dp(c, 12));
        row.addView(CloudItemArt.tile(c, item, TILE, icon), new LinearLayout.LayoutParams(CloudUi.dp(c, TILE), CloudUi.dp(c, TILE)));
        row.setLayoutParams(CloudUi.matchWrap());
        return row;
    }

    private static LinearLayout texts(Context c, LinearLayout row) {
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = CloudUi.weight(1f);
        lp.setMarginStart(CloudUi.dp(c, GAP));
        row.addView(texts, lp);
        return texts;
    }

    /** The rows in one group, with hairlines from where their text starts. */
    static LinearLayout group(Context c, List<View> rows) {
        LinearLayout group = CloudUi.group(c);
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) {
                View line = CloudUi.rowDivider(c);
                ((LinearLayout.LayoutParams) line.getLayoutParams()).setMarginStart(CloudUi.dp(c, START + TILE + GAP));
                group.addView(line);
            }
            group.addView(rows.get(i));
        }
        return group;
    }
}
