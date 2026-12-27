package gg.projects.mobile.cloud;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import gg.projects.mobile.cloud.auto.AutoSettings;

/**
 * An account's settings as the questions the site and the launcher ask (PHONE-059; afk-web {@code setup/answers.ts}):
 * which question holds a setting, a row or a refused field, and each question's answer in one plain sentence. A hidden
 * command is answered with its preview, never with its text. Plain Java, JVM-tested; the words come from the screen.
 */
public final class CloudQuestions {
    private CloudQuestions() {}

    /** In the list's order, each with its item (the site's pictures). The auto modes show only while the account has them. */
    public enum Question {
        SERVER("minecraft:compass"),
        LOGIN("minecraft:trial_key"),
        JOIN("minecraft:command_block"),
        REPLIES("minecraft:oak_sign"),
        FISHING("minecraft:fishing_rod"),
        MINING("minecraft:diamond_pickaxe"),
        MORE("minecraft:comparator");

        public final String item;

        Question(String item) {
            this.item = item;
        }
    }

    /** The answers' sentences, in the player's language. */
    public interface Words {
        /** {@code version} null: found by itself. */
        String server(String address, @Nullable String version);

        String login(String preview);

        String loginMany(int count);

        String noLogin();

        String join(int delay, String text);

        String joinMany(int count, String first);

        String noJoin();

        String replies(int count, String phrases);

        String noReplies();
    }

    /** The auto modes' sentences. */
    public interface AutoWords {
        String limited();

        String fishing(boolean on);

        String miningOff();

        String miningAll();

        String miningOne(String block);

        String miningSome(int kinds);

        String keep();

        String command(String command);

        String look();

        String idle();

        String itemName(String id);
    }

    /** Whether a command is sent on joining (the others repeat). */
    public static boolean atJoin(CloudEdit.Command command) {
        return !"interval".equals(command.on) && !"daily".equals(command.on);
    }

    /**
     * The rows that are the login itself: those saved hidden, and those added under that question in this visit. A row
     * keeps its question until it is saved, so one hidden or shown meanwhile does not move away under the player's hands.
     */
    public static Set<String> loginIds(CloudEdit.Config saved, Collection<String> added) {
        Set<String> ids = new HashSet<>(added);
        for (CloudEdit.Command c : saved.commands) if (atJoin(c) && c.words.secretKind()) ids.add(c.id);
        return ids;
    }

    /** The question that holds a command. */
    public static Question of(CloudEdit.Command command, Set<String> login) {
        if (!atJoin(command)) return Question.MORE;
        return login.contains(command.id) ? Question.LOGIN : Question.JOIN;
    }

    /** The question that holds what a save refused. */
    public static Question of(CloudEdit.Issue issue, CloudEdit.Config config, Set<String> login) {
        if ("rules".equals(issue.place)) return Question.REPLIES;
        if ("commands".equals(issue.place)) {
            return issue.index >= 0 && issue.index < config.commands.size() ? of(config.commands.get(issue.index), login) : Question.JOIN;
        }
        if (issue.field.startsWith(AutoSettings.FISHING)) return Question.FISHING;
        if (issue.field.startsWith(AutoSettings.MINING)) return Question.MINING;
        switch (issue.field) {
            case "server":
            case "port":
            case "version":
                return Question.SERVER;
            default:
                return Question.MORE;
        }
    }

    /** The next row above ({@code up}) or below that the same question holds; -1 for none. */
    public static int neighbour(CloudEdit.Config config, Set<String> login, int index, boolean up) {
        Question question = of(config.commands.get(index), login);
        for (int i = index + (up ? -1 : 1); i >= 0 && i < config.commands.size(); i += up ? -1 : 1) {
            if (of(config.commands.get(i), login) == question) return i;
        }
        return -1;
    }

    /** Where a new command goes: a login before everything else sent on joining, another one after those, a repeated one last. */
    public static int placeFor(CloudEdit.Config config, Set<String> login, Question question) {
        int place = config.commands.size();
        if (question == Question.LOGIN) {
            for (int i = 0; i < config.commands.size(); i++) if (of(config.commands.get(i), login) == Question.JOIN) return i;
        } else if (question == Question.JOIN) {
            place = 0;
            for (int i = 0; i < config.commands.size(); i++) if (atJoin(config.commands.get(i))) place = i + 1;
        }
        return place;
    }

    /** Whether the settings a question holds differ from the saved ones (name, address, version and language are the screen's). */
    public static boolean differs(Question question, CloudEdit.Config now, CloudEdit.Config saved, Set<String> login) {
        switch (question) {
            case LOGIN:
            case JOIN:
                return !sameCommands(question, now, saved, login);
            case REPLIES:
                if (now.rules.size() != saved.rules.size()) return true;
                for (int i = 0; i < now.rules.size(); i++) if (!now.rules.get(i).same(saved.rules.get(i))) return true;
                return false;
            case FISHING:
                return now.fishing != null;
            case MINING:
                return now.mining != null;
            case MORE:
                return !now.owner.equals(saved.owner) || now.antiAfk != saved.antiAfk || now.delayMin != saved.delayMin
                        || now.delayMax != saved.delayMax || differs(now.inventory, saved.inventory) || differs(now.movement, saved.movement)
                        || !sameCommands(question, now, saved, login);
            default:
                return false;
        }
    }

    private static boolean differs(@Nullable Boolean a, @Nullable Boolean b) {
        return a == null ? b != null : !a.equals(b);
    }

    private static boolean sameCommands(Question question, CloudEdit.Config a, CloudEdit.Config b, Set<String> login) {
        List<CloudEdit.Command> as = held(question, a, login);
        List<CloudEdit.Command> bs = held(question, b, login);
        if (as.size() != bs.size()) return false;
        for (int i = 0; i < as.size(); i++) if (!as.get(i).same(bs.get(i))) return false;
        return true;
    }

    /** The commands a question holds, in their order. */
    public static List<CloudEdit.Command> held(Question question, CloudEdit.Config config, Set<String> login) {
        List<CloudEdit.Command> out = new ArrayList<>();
        for (CloudEdit.Command c : config.commands) if (of(c, login) == question) out.add(c);
        return out;
    }

    /** A line as it may be shown: a hidden one as its preview, never its text. */
    public static String shown(CloudEdit.Words words) {
        switch (words.kind) {
            case SEALED: return words.preview == null ? "******" : words.preview;
            case SECRET: return CloudText.preview(words.text);
            default: return words.text.trim();
        }
    }

    /** An answer as it is shown: a command keeps its slash when the line breaks (Android breaks after a slash). */
    public static String unbroken(String answer) {
        return answer.replaceAll("(^|[\\s\"])/(?=\\S)", "$1/\u2060");
    }

    public static String server(String address, String version, Words words) {
        return words.server(address.isEmpty() ? "-" : address, version.isEmpty() || "auto".equals(version) ? null : version);
    }

    /** What the login question answers; rows turned off do nothing, so they are not counted. */
    public static String login(CloudEdit.Config config, Set<String> login, Words words) {
        List<CloudEdit.Command> rows = used(Question.LOGIN, config, login);
        if (rows.isEmpty()) return words.noLogin();
        return rows.size() == 1 ? words.login(shown(rows.get(0).words)) : words.loginMany(rows.size());
    }

    public static String join(CloudEdit.Config config, Set<String> login, Words words) {
        List<CloudEdit.Command> rows = used(Question.JOIN, config, login);
        if (rows.isEmpty()) return words.noJoin();
        String first = shown(rows.get(0).words);
        return rows.size() == 1 ? words.join(rows.get(0).delay, first) : words.joinMany(rows.size(), first);
    }

    private static List<CloudEdit.Command> used(Question question, CloudEdit.Config config, Set<String> login) {
        List<CloudEdit.Command> out = new ArrayList<>();
        for (CloudEdit.Command c : held(question, config, login)) if (c.enabled && !shown(c.words).isEmpty()) out.add(c);
        return out;
    }

    public static String replies(CloudEdit.Config config, Words words) {
        List<String> phrases = new ArrayList<>();
        for (CloudEdit.Rule r : config.rules) if (r.enabled && !r.pattern.trim().isEmpty()) phrases.add('"' + r.pattern.trim() + '"');
        if (phrases.isEmpty()) return words.noReplies();
        return words.replies(phrases.size(), phrases.size() == 1 ? phrases.get(0) : phrases.get(0) + ", " + phrases.get(1));
    }

    /** Whether the rules already answer to {@code phrase} (a ready-made rule is added once). */
    public static boolean answers(CloudEdit.Config config, String phrase) {
        for (CloudEdit.Rule r : config.rules) if (r.pattern.trim().toLowerCase(Locale.ROOT).equals(phrase.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    public static String fishing(AutoSettings.Fishing f, boolean limited, AutoWords words) {
        if (limited) return words.limited();
        if (!f.enabled) return words.fishing(false);
        return words.fishing(true) + full(f.full, words) + (f.look ? words.look() : "");
    }

    public static String mining(AutoSettings.Mining m, boolean limited, AutoWords words) {
        if (limited) return words.limited();
        if (!m.enabled) return words.miningOff();
        String what;
        if (m.blocks == null) {
            what = words.miningAll();
        } else {
            int kinds = 0;
            String only = "";
            for (AutoSettings.Choice choice : AutoSettings.MINING_CHOICES) {
                if (!choice.in(m.blocks)) continue;
                if (kinds++ == 0) only = choice.ids.get(0);
            }
            what = kinds == 1 ? words.miningOne(words.itemName(only)) : words.miningSome(kinds);
        }
        return what + full(m.full, words) + (m.idle.any() ? words.idle() : "");
    }

    /** What it does once the inventory is full; nothing for the plain wait (also while moderation holds the command). */
    private static String full(AutoSettings.Full full, AutoWords words) {
        if (AutoSettings.FULL_KEEP.equals(full.what)) return words.keep();
        if (AutoSettings.FULL_COMMAND.equals(full.what) && !full.paused && full.command != null && !full.command.trim().isEmpty()) {
            return words.command(full.command.trim());
        }
        return "";
    }
}
