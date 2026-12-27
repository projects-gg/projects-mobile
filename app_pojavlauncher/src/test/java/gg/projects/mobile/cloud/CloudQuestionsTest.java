package gg.projects.mobile.cloud;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import gg.projects.mobile.cloud.CloudQuestions.Question;
import gg.projects.mobile.cloud.auto.AutoSettings;

/** The settings as questions (PHONE-059): the site's answers.test.ts cases, and that no hidden text is ever in an answer. */
public class CloudQuestionsTest {
    private static final Set<String> NONE = Collections.emptySet();

    private static final CloudQuestions.Words WORDS = new CloudQuestions.Words() {
        @Override
        public String server(String address, String version) {
            return address + ", sürüm " + (version == null ? "otomatik" : version);
        }

        @Override
        public String login(String preview) {
            return "Girişte " + preview + " yazar";
        }

        @Override
        public String loginMany(int count) {
            return "Girişte " + count + " gizli komut yazar";
        }

        @Override
        public String noLogin() {
            return "Giriş komutu yok";
        }

        @Override
        public String join(int delay, String text) {
            return delay + " sn sonra " + text + " yazar";
        }

        @Override
        public String joinMany(int count, String first) {
            return count + " komut yazar: " + first + " ve diğerleri";
        }

        @Override
        public String noJoin() {
            return "Bir şey yazmaz";
        }

        @Override
        public String replies(int count, String phrases) {
            return count + " kural: " + phrases;
        }

        @Override
        public String noReplies() {
            return "Yanıt vermez";
        }
    };

    private static CloudEdit.Command command(String id, String on, CloudEdit.Words words) {
        return new CloudEdit.Command(id, true, on, 5, 300, 600, Collections.<String>emptyList(), words);
    }

    private static CloudEdit.Rule rule(String pattern) {
        return new CloudEdit.Rule("r_" + pattern, true, pattern, false, "any", false, 30, CloudEdit.Words.plain("x"));
    }

    private static CloudEdit.Config config(CloudEdit.Command... commands) {
        CloudEdit.Config config = new CloudEdit.Config("", true, 60, 120);
        config.commands.addAll(Arrays.asList(commands));
        return config;
    }

    @Test
    public void anEmptyAccountSaysSo() {
        CloudEdit.Config config = config();
        assertEquals("play.example.net, sürüm otomatik", CloudQuestions.server("play.example.net", "auto", WORDS));
        assertEquals("play.example.net:25570, sürüm 1.21.4", CloudQuestions.server("play.example.net:25570", "1.21.4", WORDS));
        assertEquals("-, sürüm otomatik", CloudQuestions.server("", "", WORDS));
        assertEquals("Giriş komutu yok", CloudQuestions.login(config, NONE, WORDS));
        assertEquals("Bir şey yazmaz", CloudQuestions.join(config, NONE, WORDS));
        assertEquals("Yanıt vermez", CloudQuestions.replies(config, WORDS));
    }

    @Test
    public void theLoginIsTheHiddenCommandAndNeverItsText() {
        CloudEdit.Config saved = config(command("a", "join", CloudEdit.Words.sealed("/login ******")),
                command("b", "join", CloudEdit.Words.plain("/server survival")), command("c", "interval", CloudEdit.Words.sealed("/ad ******")));
        Set<String> login = CloudQuestions.loginIds(saved, NONE);
        assertEquals("a repeated hidden command is no login", Collections.singleton("a"), login);
        assertEquals("Girişte /login ****** yazar", CloudQuestions.login(saved, login, WORDS));
        assertEquals("5 sn sonra /server survival yazar", CloudQuestions.join(saved, login, WORDS));

        CloudEdit.Config typed = config(command("a", "join", CloudEdit.Words.secret("/login hunter22")),
                command("b", "join", CloudEdit.Words.revealed("/pin 4821", "/pin ****")));
        for (Set<String> ids : Arrays.asList(CloudQuestions.loginIds(typed, NONE), NONE)) {
            String all = CloudQuestions.login(typed, ids, WORDS) + CloudQuestions.join(typed, ids, WORDS);
            assertFalse(all, all.contains("hunter22") || all.contains("4821"));
        }
        typed.commands.get(1).words = CloudEdit.Words.secret("/pin 4821");
        assertEquals("Girişte 2 gizli komut yazar", CloudQuestions.login(typed, CloudQuestions.loginIds(typed, NONE), WORDS));
    }

    @Test
    public void aRowAddedUnderTheLoginStaysThere() {
        CloudEdit.Config saved = config(command("b", "join", CloudEdit.Words.plain("/kit")));
        Set<String> login = CloudQuestions.loginIds(saved, new HashSet<>(Collections.singletonList("new")));
        CloudEdit.Command added = command("new", "start", CloudEdit.Words.plain("/register"));
        assertEquals(Question.LOGIN, CloudQuestions.of(added, login));
        assertEquals("the login goes before what else is sent on joining", 0, CloudQuestions.placeFor(saved, login, Question.LOGIN));
        saved.commands.add(0, added);
        assertEquals(2, CloudQuestions.placeFor(saved, login, Question.JOIN));
        assertEquals(2, CloudQuestions.placeFor(saved, login, Question.MORE));
    }

    @Test
    public void whatIsTurnedOffIsNotPromised() {
        CloudEdit.Config config = config(command("b", "join", CloudEdit.Words.plain("/kit")), command("d", "join", CloudEdit.Words.plain("/fly")));
        assertEquals("2 komut yazar: /kit ve diğerleri", CloudQuestions.join(config, NONE, WORDS));
        config.commands.get(0).enabled = false;
        assertEquals("5 sn sonra /fly yazar", CloudQuestions.join(config, NONE, WORDS));
        config.rules.add(rule("selam"));
        config.rules.add(rule("naber"));
        config.rules.add(rule("neredesin"));
        assertEquals("3 kural: \"selam\", \"naber\"", CloudQuestions.replies(config, WORDS));
        config.rules.get(0).enabled = false;
        config.rules.get(1).enabled = false;
        assertEquals("1 kural: \"neredesin\"", CloudQuestions.replies(config, WORDS));
        assertTrue(CloudQuestions.answers(config, "Selam"));
        assertFalse(CloudQuestions.answers(config, "giriş yap"));
    }

    @Test
    public void everyRefusedFieldHasItsQuestion() {
        CloudEdit.Config config = config(command("a", "join", CloudEdit.Words.sealed("/login ***")), command("b", "reconnect", CloudEdit.Words.plain("/kit")),
                command("c", "daily", CloudEdit.Words.plain("/daily")));
        Set<String> login = CloudQuestions.loginIds(config, NONE);
        assertEquals(Question.LOGIN, CloudQuestions.of(new CloudEdit.Issue("commands", 0, "text", "x"), config, login));
        assertEquals(Question.JOIN, CloudQuestions.of(new CloudEdit.Issue("commands", 1, "delay", "x"), config, login));
        assertEquals(Question.MORE, CloudQuestions.of(new CloudEdit.Issue("commands", 2, "at", "x"), config, login));
        assertEquals(Question.JOIN, CloudQuestions.of(new CloudEdit.Issue("commands", 9, "text", "x"), config, login));
        assertEquals(Question.REPLIES, CloudQuestions.of(new CloudEdit.Issue("rules", 0, "ownerOnly", "x"), config, login));
        String[][] general = {{"server", "SERVER"}, {"port", "SERVER"}, {"version", "SERVER"}, {"name", "MORE"}, {"owner", "MORE"}, {"antiAfk", "MORE"},
                {"movement", "MORE"}, {"fishing", "FISHING"}, {"fishing.command", "FISHING"}, {"mining.blocks", "MINING"}};
        for (String[] g : general) {
            assertEquals(g[0], g[1], CloudQuestions.of(new CloudEdit.Issue("general", -1, g[0], "x"), config, login).name());
        }
    }

    @Test
    public void aMoveStaysAmongTheQuestionsOwnRows() {
        CloudEdit.Config config = config(command("b", "join", CloudEdit.Words.plain("/kit")), command("a", "join", CloudEdit.Words.sealed("/login ***")),
                command("c", "daily", CloudEdit.Words.plain("/daily")), command("d", "start", CloudEdit.Words.plain("/fly")));
        Set<String> login = CloudQuestions.loginIds(config, NONE);
        assertEquals(3, CloudQuestions.neighbour(config, login, 0, false));
        assertEquals(0, CloudQuestions.neighbour(config, login, 3, true));
        assertEquals(-1, CloudQuestions.neighbour(config, login, 0, true));
        assertEquals(-1, CloudQuestions.neighbour(config, login, 1, false));
        assertEquals(-1, CloudQuestions.neighbour(config, login, 2, true));
    }

    @Test
    public void onlyTheChangedQuestionIsMarkedChanged() {
        CloudEdit.Config saved = config(command("a", "join", CloudEdit.Words.sealed("/login ***")), command("b", "join", CloudEdit.Words.plain("/kit")),
                command("c", "interval", CloudEdit.Words.plain("/ad")));
        saved.rules.add(rule("selam"));
        Set<String> login = CloudQuestions.loginIds(saved, NONE);
        CloudEdit.Config now = saved.copy();
        assertEquals("[]", changed(now, saved, login));
        now.commands.get(1).delay = 9;
        assertEquals("[JOIN]", changed(now, saved, login));
        now.commands.remove(0);
        assertEquals("[LOGIN, JOIN]", changed(now, saved, login));
        now = saved.copy();
        now.owner = "Kuzgun_21";
        assertEquals("[MORE]", changed(now, saved, login));
        now = saved.copy();
        now.commands.get(2).everyMin = 400;
        now.rules.clear();
        assertEquals("[REPLIES, MORE]", changed(now, saved, login));
        now = saved.copy();
        now.mining = AutoSettings.Mining.defaults();
        now.inventory = true;
        assertEquals("[MINING, MORE]", changed(now, saved, login));
    }

    private static String changed(CloudEdit.Config now, CloudEdit.Config saved, Set<String> login) {
        java.util.List<Question> out = new java.util.ArrayList<>();
        for (Question q : Question.values()) if (CloudQuestions.differs(q, now, saved, login)) out.add(q);
        return out.toString();
    }

    private static final CloudQuestions.AutoWords AUTO = new CloudQuestions.AutoWords() {
        @Override
        public String limited() {
            return "kapalı";
        }

        @Override
        public String fishing(boolean on) {
            return on ? "tutar" : "tutmaz";
        }

        @Override
        public String miningOff() {
            return "kazmaz";
        }

        @Override
        public String miningAll() {
            return "hepsini kırar";
        }

        @Override
        public String miningOne(String block) {
            return "yalnız " + block;
        }

        @Override
        public String miningSome(int kinds) {
            return kinds + " tür";
        }

        @Override
        public String keep() {
            return ", sürer";
        }

        @Override
        public String command(String command) {
            return ", dolunca " + command;
        }

        @Override
        public String look() {
            return ", bakar";
        }

        @Override
        public String idle() {
            return ", hareket eder";
        }

        @Override
        public String itemName(String id) {
            return id.substring(id.indexOf(':') + 1);
        }
    };

    @Test
    public void aCommandKeepsItsSlashOnTheLine() {
        assertEquals("dolunca /\u2060sell all, \"/\u2060spawn\" 7/24", CloudQuestions.unbroken("dolunca /sell all, \"/spawn\" 7/24"));
        assertEquals("/\u2060login ******", CloudQuestions.unbroken("/login ******"));
    }

    @Test
    public void theAutoModesSayWhatTheyDo() {
        AutoSettings.Fishing fishing = AutoSettings.Fishing.defaults();
        fishing.enabled = false;
        assertEquals("tutmaz", CloudQuestions.fishing(fishing, false, AUTO));
        fishing.enabled = true;
        fishing.look = true;
        fishing.full.what = AutoSettings.FULL_COMMAND;
        fishing.full.command = " /sell all ";
        assertEquals("tutar, dolunca /sell all, bakar", CloudQuestions.fishing(fishing, false, AUTO));
        fishing.full.command = "";
        fishing.look = false;
        assertEquals("no command yet: it waits", "tutar", CloudQuestions.fishing(fishing, false, AUTO));
        assertEquals("kapalı", CloudQuestions.fishing(fishing, true, AUTO));

        AutoSettings.Mining mining = AutoSettings.Mining.defaults();
        mining.enabled = true;
        mining.blocks = null;
        mining.idle.look = mining.idle.sneak = mining.idle.jump = mining.idle.step = false;
        assertEquals("hepsini kırar", CloudQuestions.mining(mining, false, AUTO));
        mining.blocks = AutoSettings.MINING_CHOICES.get(0).ids;
        mining.full.what = AutoSettings.FULL_KEEP;
        mining.idle.jump = true;
        String only = AUTO.itemName(mining.blocks.get(0));
        assertEquals("yalnız " + only + ", sürer, hareket eder", CloudQuestions.mining(mining, false, AUTO));
        mining.blocks = Arrays.asList(AutoSettings.MINING_CHOICES.get(0).ids.get(0), AutoSettings.MINING_CHOICES.get(1).ids.get(0));
        assertEquals("2 tür, sürer, hareket eder", CloudQuestions.mining(mining, false, AUTO));
        mining.enabled = false;
        assertEquals("kazmaz", CloudQuestions.mining(mining, false, AUTO));
    }
}
