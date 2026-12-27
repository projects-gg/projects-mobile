package gg.projects.mobile.strings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The app speaks to players as "siz", as the launcher and the sites do (the owner, 30 Nov 2026). This reads every
 * Turkish text (values-tr and the Turkish literals in our Java code) and fails on a "sen" form: a pronoun, a verb
 * ending or past tense of the second person singular, a sentence that ends on a bare command, or a label that is one
 * ("Kapat" is "Kapatın"). The rules are the launcher's (apps/launcher/src/locales/siz.test.ts). A player's own words
 * and the game's, and the key caps on the touch controls, are listed one by one.
 */
public class PoliteTurkishTest {
    private static final File RES = new File("src/main/res");
    private static final File JAVA = new File("src/main/java/gg/projects/mobile");
    private static final Locale TURKISH = new Locale("tr");
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    /** Texts that stay as they are, by name. */
    private static final Set<String> QUOTED = new HashSet<>(Arrays.asList(
            "projects_welcome_text", // the greeting a player sends to a new member, as their own chat message
            "projects_control_show", // a key cap on the touch controls, like GİZLE and MENÜ
            "projects_questions_server", // "Nereye girsin?": asks about the account, not the player
            "projects_questions_password_match")); // what a server itself writes in chat

    /** Texts in Java code that stay as they are. */
    private static final Set<String> QUOTED_IN_CODE = new HashSet<>(Arrays.asList(
            "%s sana fısıldıyor: %s", "%s adlı oyuncuya fısıldıyorsun: %s", // the game's own chat lines
            "Tuşları gizle")); // a key's name in the controls editor

    private static Pattern word(String pattern) {
        return Pattern.compile("(?<!\\p{L})(?:" + pattern + ")(?!\\p{L})", FLAGS);
    }

    private static final Pattern PRONOUNS = word("sen|sana|seni|senin|sende|senden|seninle|kendin|kendine|kendini");

    /** Endings only the second person singular has ("-ebilirsin", "-iyorsun", "-mazsın", "-dığın"...). */
    private static final Pattern[] ENDINGS = {
            word("\\p{L}+[ae]bilirsin"), word("\\p{L}+(?:ıyor|iyor|uyor|üyor|yor)s(?:un|an)"), word("\\p{L}+(?:acak|ecek)s[ıi]n"),
            word("\\p{L}+m[ae]zs[ıiae]n"), word("\\p{L}+[aeıiouöü]rs[ıiuüae]n"), word("\\p{L}+m[ae]l[ıi]s[ıi]n"),
            word("\\p{L}+m[ıiuü]şs[ıiuü]n"), word("\\p{L}+[dt][ıiuü]ys[ae]n"), word("\\p{L}+[dt][ıiuü][ğk][ıiuü]n"),
            word("\\p{L}+[ae]ca[ğk][ıi]n"), word("değilsin|hoş geldin")};

    /** The past tense ("yaptın"); a polite command on a stem that ends in "t", some nouns and "let it" forms look the same. */
    private static final Pattern PAST = word("\\p{L}*[bcçdfgğhjklmnprsştvyz][dt][ıiuü]n");
    private static final Set<String> NOT_PAST = new HashSet<>(Arrays.asList("altın", "kısaltın", "küçültün", "düzeltin", "yükseltin",
            "iletin", "belirtin", "uzatın", "azaltın", "artırın", "boşaltın", "daraltın", "versin", "sorsun", "görsün", "sürsün", "dursun", "korsan"));

    private static final Pattern COMMAND_AT_END = Pattern.compile("(?<!\\p{L})(?:dene|bekle|tıkla|dokun|seç|kaydet|düzelt|yenile|uzat|"
            + "yükselt|onayla|işaretle|vazgeç|kapat|göster|gizle|bak|yaz|gir|aç|sil|ekle|kopyala|indir|yükle|gönder|bağlan|katıl|oku|"
            + "kullan|unutma|git|et|ol|yap)[.;:]?\\s*$", FLAGS);

    private static final Set<String> BARE = new HashSet<>(Arrays.asList(("kaydet vazgeç kapat kopyala dene sil aç göster güncelle ekle seç "
            + "yenile yayınla onayla kaldır düzenle gönder indir yükle başlat durdur taşı gizle değiştir sıfırla bağla bağlan oku reddet "
            + "paylaş uygula temizle bekle incele engelle bildir çıkar oluştur aktar katıl dön bitir çalıştır tıkla yaz gir bırak boşalt "
            + "iste sürdür uzat yükselt düzelt işaretle ara bul kur ayır eşle denetle klonla dağıt devret ata hatırlat izle sustur").split(" ")));
    /** Bare commands that are also words elsewhere: only as the last of several words. */
    private static final Set<String> BARE_AFTER_WORD = new HashSet<>(Arrays.asList("git", "al", "et", "ver", "bak", "yap", "ol", "çık", "at", "geç", "oyna"));
    /** "Verilerimi Silin": a polite command on things named as the speaker's own. */
    private static final Pattern MINE_THEN_COMMAND = word("\\p{L}+(?:lar|ler)[ıi]m[ıiae]\\s+\\p{L}+[ıiuü]n");

    private static String bareLabel(String text) {
        String line = text.trim();
        if (line.isEmpty() || line.matches("(?s).*[.!?…:]$") || line.matches("(?s).*[{}<>=/\\\\].*")) return null;
        String[] words = line.split("\\s+");
        if (words.length > 5) return null;
        String last = words[words.length - 1].toLowerCase(TURKISH);
        if (BARE.contains(last) && last.length() > 1) return line;
        return BARE_AFTER_WORD.contains(last) && words.length > 1 ? line : null;
    }

    /** What a Turkish text says in the "sen" form, or nothing. */
    static List<String> senForms(String text) {
        List<String> found = new ArrayList<>();
        String bare = bareLabel(text);
        if (bare != null) found.add(bare);
        Matcher pronoun = PRONOUNS.matcher(text);
        if (pronoun.find()) found.add(pronoun.group());
        for (Pattern ending : ENDINGS) {
            Matcher hit = ending.matcher(text);
            while (hit.find()) if (!NOT_PAST.contains(hit.group().toLowerCase(TURKISH))) found.add(hit.group());
        }
        Matcher past = PAST.matcher(text);
        while (past.find()) if (!NOT_PAST.contains(past.group().toLowerCase(TURKISH))) found.add(past.group());
        for (String sentence : text.split("(?<=[.!?])\\s+")) {
            if (COMMAND_AT_END.matcher(sentence).find() && sentence.trim().split("\\s+").length > 1) found.add(sentence.trim());
        }
        Matcher mine = MINE_THEN_COMMAND.matcher(text);
        while (mine.find()) found.add(mine.group());
        return found;
    }

    /** An Android string as it is shown: escapes and markup gone. */
    private static String shown(String raw) {
        return raw.replaceAll("<[^>]+>", " ").replace("\\n", " ").replaceAll("\\\\(.)", "$1").replace('\u00a0', ' ').replaceAll("\\s+", " ").trim();
    }

    @Test
    public void everyTurkishTextSpeaksToThePlayerAsSiz() throws Exception {
        TreeSet<String> found = new TreeSet<>();
        int texts = 0;
        for (File file : new File(RES, "values-tr").listFiles()) {
            if (!file.getName().endsWith(".xml")) continue;
            Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file);
            for (String tag : new String[]{"string", "item"}) {
                NodeList nodes = document.getElementsByTagName(tag);
                for (int i = 0; i < nodes.getLength(); i++) {
                    Element element = (Element) nodes.item(i);
                    String name = element.getAttribute("name");
                    if (name.isEmpty()) name = ((Element) element.getParentNode()).getAttribute("name");
                    texts++;
                    if (QUOTED.contains(name)) continue;
                    String text = shown(element.getTextContent());
                    for (String form : senForms(text)) found.add(file.getName() + " " + name + ": " + form + " (" + text + ")");
                }
            }
        }
        assertTrue("texts read: " + texts, texts > 3500);
        assertEquals(Collections.emptySet(), found);
    }

    @Test
    public void theTurkishTextsInOurCodeSpeakToThePlayerAsSiz() throws IOException {
        // "..." with a Turkish letter on a line that isn't a comment. ControlLabels holds key caps and old layouts' words;
        // its editor note is the default layout's, read below. AfkChatRules holds the patterns of the game's chat lines.
        Pattern literal = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
        TreeSet<String> found = new TreeSet<>();
        List<File> files = new ArrayList<>();
        walk(JAVA, files);
        assertTrue(files.size() > 200);
        for (File file : files) {
            if (file.getName().equals("ControlLabels.java") || file.getName().equals("AfkChatRules.java")) continue;
            for (String line : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\r?\n")) {
                String code = line.trim();
                if (code.startsWith("*") || code.startsWith("//") || code.startsWith("/*")) continue;
                int comment = code.indexOf(" // ");
                Matcher hit = literal.matcher(comment > 0 ? code.substring(0, comment) : code);
                while (hit.find()) {
                    String text = shown(hit.group(1));
                    if (QUOTED_IN_CODE.contains(text) || !text.matches("(?s).*[çğıöşüÇĞİÖŞÜ].*")) continue;
                    for (String form : senForms(text)) found.add(file.getName() + ": " + form + " (" + text + ")");
                }
            }
        }
        assertEquals(Collections.emptySet(), found);
        String layout = new String(Files.readAllBytes(new File("src/main/assets/default.json").toPath()), StandardCharsets.UTF_8);
        assertTrue(layout.contains("HOŞ GELDİNİZ") && layout.contains("BİR TUŞA DOKUNUN"));
    }

    private static void walk(File folder, List<File> out) {
        for (File file : folder.listFiles()) {
            if (file.isDirectory()) walk(file, out);
            else if (file.getName().endsWith(".java")) out.add(file);
        }
    }

    @Test
    public void theRulesTellSenFromSiz() {
        for (String sen : new String[]{"Tekrar dene.", "Kapat", "Arkadaş Ekle", "Davet Et", "Bunu yapamazsın.", "Ekipten ayrıldın", "Sana soruldu",
                "Kaydetmezsen silinir ve kaydedilmiş sayılmaz, çıkarsan", "Verilerimi Silin", "Geri Ara", "Adını yaz.", "Seçtiğin hesap"}) {
            assertTrue(sen, !senForms(sen).isEmpty());
        }
        for (String siz : new String[]{"Tekrar deneyin.", "Kapatın", "Arkadaş Ekleyin", "Davet Edin", "Bunu yapamazsınız.", "Ekipten ayrıldınız",
                "Size soruldu", "Verilerinizi Silin", "Geri Arayın", "Adınızı yazın.", "Seçtiğiniz hesap", "Altın", "Ekran Kapalıyken de Sürsün",
                "Tek Seferde Versin", "Hesabın ayarları", "OYNA", "Sınırı Artırın", "Sesli Sohbet"}) {
            assertEquals(siz, Collections.emptyList(), senForms(siz));
        }
    }
}
