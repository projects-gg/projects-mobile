package gg.projects.mobile.social;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** HESAP-KURTARMA: the merge offer read as the desktop reads it (its vectors), and the card that carries it. */
public class MergeOfferTest {
    private static final String TICKET = "sealed.ticket";

    private static MergeOffer merge(String json) {
        return MergeOffer.read(Json.parse(json));
    }

    private static SocialProblem taken(String merge) {
        return SocialProblem.of(409, "{\"error\":{\"code\":\"identity_taken\",\"message\":\"x\"" + merge + "}}", null, false);
    }

    private static MergeOffer allowed() {
        return merge("{\"offer\":\"" + TICKET + "\",\"allowed\":true,\"why\":null,\"provider\":\"microsoft\","
                + "\"account\":{\"name\":\"Elder_07\",\"username\":\"elder07\",\"ways\":[\"microsoft\"]},"
                + "\"brings\":{\"friends\":3,\"crews\":1,\"badges\":0,\"minecraft\":true}}");
    }

    @Test
    public void aRefusedLinkCarriesAReadableOffer() {
        SocialProblem problem = taken(",\"merge\":{\"offer\":\"" + TICKET + "\",\"allowed\":true,\"why\":null,\"provider\":\"microsoft\","
                + "\"account\":{\"name\":\"Elder_07\",\"username\":\"elder07\",\"avatar\":null,\"createdOn\":\"2026-11-02\","
                + "\"lastSeenOn\":\"2026-12-01\",\"ways\":[\"microsoft\",\"pigeon\"]},"
                + "\"brings\":{\"friends\":3,\"crews\":1,\"badges\":0,\"minecraft\":true}}");
        assertEquals(SocialProblem.Kind.IDENTITY_TAKEN, problem.kind);
        assertNotNull(problem.merge);
        assertEquals(TICKET, problem.merge.offer);
        assertEquals(Collections.singletonList("microsoft"), problem.merge.ways);
        assertNotNull(problem.merge.brings);
        assertEquals(3, problem.merge.brings.friends);
        assertTrue(problem.merge.brings.minecraft);
        // The sealed offer is never printed.
        assertFalse((problem + " " + problem.merge).contains(TICKET));
    }

    @Test
    public void whatThisVersionCannotUseIsThePlainRefusal() {
        for (String merge : new String[]{"", ",\"merge\":null", ",\"merge\":\"yes\"", ",\"merge\":[]",
                ",\"merge\":{\"allowed\":true,\"account\":{\"name\":\"a\"}}",
                ",\"merge\":{\"offer\":\"\",\"allowed\":true,\"account\":{\"name\":\"a\"}}",
                ",\"merge\":{\"offer\":\"t\",\"account\":{\"name\":\"a\"}}",
                ",\"merge\":{\"offer\":\"t\",\"allowed\":\"yes\",\"account\":{\"name\":\"a\"}}",
                ",\"merge\":{\"offer\":\"t\",\"allowed\":true}",
                ",\"merge\":{\"offer\":\"t\",\"allowed\":true,\"account\":{}}"}) {
            SocialProblem problem = taken(merge);
            assertEquals(merge, SocialProblem.Kind.IDENTITY_TAKEN, problem.kind);
            assertNull(merge, problem.merge);
        }
        char[] tooLong = new char[MergeOffer.MAX_OFFER + 1];
        Arrays.fill(tooLong, 'x');
        assertNull(merge("{\"offer\":\"" + new String(tooLong) + "\",\"allowed\":true,\"account\":{\"name\":\"a\"}}"));
    }

    @Test
    public void anOfferReadsLeniently() {
        MergeOffer offer = merge("{\"offer\":\"t\",\"allowed\":true,\"why\":null,\"provider\":\"discord\","
                + "\"account\":{\"name\":\" Elder_07 \",\"username\":\"elder07\",\"avatar\":\"https://cdn.discordapp.com/a.png\","
                + "\"createdOn\":\"2026-11-02\",\"lastSeenOn\":null,\"ways\":[\"microsoft\",\"discord\",\"discord\",7]},"
                + "\"brings\":{\"friends\":2,\"crews\":\"x\",\"badges\":-4,\"minecraft\":1}}");
        assertEquals("Elder_07", offer.name);
        assertEquals(Arrays.asList("discord", "microsoft"), offer.ways);
        assertEquals("2026-11-02", offer.createdOn);
        assertNull(offer.lastSeenOn);
        assertEquals("https://cdn.discordapp.com/a.png", offer.avatar);
        assertEquals(2, offer.brings.friends);
        assertEquals(0, offer.brings.crews);
        assertEquals(0, offer.brings.badges);
        assertFalse(offer.brings.minecraft);
        // The service's way in, not the one being linked; the other one is named in the steps.
        assertEquals("discord", offer.provider("microsoft"));
        assertEquals("microsoft", offer.otherWay("discord"));
    }

    @Test
    public void theFaceIsTheDiscordPictureOrTheLetter() {
        String hash = "0123456789abcdef0123456789abcdef";
        String account = "{\"allowed\":false,\"account\":{\"name\":\"Elder_07\",\"username\":\"elder07\",\"avatar\":";
        SocialModel.Profile face = merge(account + "\"https://cdn.discordapp.com/avatars/123456789012345678/" + hash + ".png?size=128\"}}").face();
        assertEquals("https://cdn.discordapp.com/avatars/123456789012345678/" + hash + ".png?size=128", face.discordAvatarUrl(128));
        assertEquals("Elder_07", face.name());
        // Another address is never asked for a picture.
        for (String avatar : new String[]{"null", "\"https://example.com/avatars/123456789012345678/" + hash + ".png\"",
                "\"https://cdn.discordapp.com/avatars/../x.png\""}) {
            assertNull(avatar, merge(account + avatar + "}}").face().discordAvatarUrl(128));
        }
    }

    @Test
    public void aRefusedMergeSaysWhyAndKeepsNoOffer() {
        Object[][] reasons = {{"\"other_ways\"", MergeOffer.Why.OTHER_WAYS}, {"\"restricted\"", MergeOffer.Why.RESTRICTED},
                {"\"protected\"", MergeOffer.Why.STAFF}, {"\"brand_new\"", MergeOffer.Why.STAFF}, {"null", MergeOffer.Why.STAFF}};
        for (Object[] reason : reasons) {
            MergeOffer offer = merge("{\"offer\":\"t\",\"allowed\":false,\"why\":" + reason[0] + ",\"provider\":\"owl\","
                    + "\"account\":{\"username\":\"elder07\",\"createdOn\":\"26-11-2\",\"avatar\":\"http://x\"},\"brings\":null}");
            assertNull(offer.offer);
            assertEquals(reason[1], offer.why);
            assertNull(offer.brings);
            // A way this version does not know: the one being linked stands in.
            assertEquals("microsoft", offer.provider("microsoft"));
            assertNull(offer.otherWay("microsoft"));
            // The name falls back to the username; odd dates and plain http pictures are none.
            assertEquals("elder07", offer.name);
            assertNull(offer.createdOn);
            assertNull(offer.avatar);
            assertTrue(offer.ways.isEmpty());
        }
    }

    @Test
    public void theCardSendsItsTicketOnceAndNotTooLate() {
        MergeCard card = new MergeCard();
        assertNull(card.begin(0));
        card.show(allowed(), "microsoft", 100);
        assertEquals("microsoft", card.provider());
        assertEquals(TICKET, card.begin(101));
        assertTrue(card.busy());
        assertNull("one merge at a time", card.begin(102));
        card.clear();
        assertNull(card.offer());
        assertFalse(card.busy());

        card.show(allowed(), "microsoft", 100);
        assertFalse(card.expired(100 + MergeCard.KEEP_SECONDS - 1));
        assertTrue(card.expired(100 + MergeCard.KEEP_SECONDS));
        assertNull(card.begin(100 + MergeCard.KEEP_SECONDS));
    }

    @Test
    public void theServicesAnswerMovesTheCard() {
        Object[][] answers = {
                {409, "{\"error\":{\"code\":\"merge_stale\"}}", MergeCard.Result.STALE, false},
                {400, "{\"error\":{\"code\":\"bad_request\"}}", MergeCard.Result.STALE, false},
                {409, "{\"error\":{\"code\":\"identity_exists\"}}", MergeCard.Result.STALE, false},
                {409, "{\"error\":{\"code\":\"identity_taken\"}}", MergeCard.Result.STALE, false},
                {403, "{\"error\":{\"code\":\"merge_refused\",\"why\":\"other_ways\"}}", MergeCard.Result.REFUSED, true},
                {429, "{\"error\":{\"code\":\"rate_limited\",\"item\":\"identity_changes\"}}", MergeCard.Result.TOO_MANY, true},
                {503, "{\"error\":{\"code\":\"unavailable\"}}", MergeCard.Result.OFFLINE, true},
                {502, "<html>", MergeCard.Result.OFFLINE, true},
                {418, "{\"error\":{\"code\":\"teapot\"}}", MergeCard.Result.FAILED, true},
        };
        for (Object[] answer : answers) {
            MergeCard card = new MergeCard();
            card.show(allowed(), "microsoft", 0);
            assertNotNull(card.begin(1));
            assertEquals(answer[2], card.failed(SocialProblem.of((Integer) answer[0], (String) answer[1], null, false)));
            assertFalse(card.busy());
            assertEquals((String) answer[1], answer[3], card.offer() != null);
            boolean refused = answer[2] == MergeCard.Result.REFUSED;
            if (card.offer() == null) continue;
            assertEquals(refused ? MergeOffer.Why.OTHER_WAYS : null, card.offer().why);
            // Refused: the reason without the ticket; otherwise the player may press again.
            assertEquals(refused ? null : TICKET, card.begin(2));
        }
        assertEquals(MergeCard.Result.OFFLINE, MergeCard.resultOf(SocialProblem.unavailable("timeout")));
    }
}
