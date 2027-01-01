package gg.projects.mobile.launch;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Android's reasons (ApplicationExitInfo) and what the player is told about them. */
public class GameDeathTest {
    private static final int EXIT_SELF = 1, SIGNALED = 2, LOW_MEMORY = 3, CRASH = 4, CRASH_NATIVE = 5, ANR = 6, USER_REQUESTED = 10;

    @Test
    public void onlyThePhonesOwnKillIsTold() {
        assertEquals(GameDeath.Cause.MEMORY, GameDeath.cause(LOW_MEMORY, 0, false, true));
        assertEquals("phones that cannot report it note the signal", GameDeath.Cause.MEMORY, GameDeath.cause(SIGNALED, 9, false, false));
        assertEquals("a phone that reports it killed this for something else", GameDeath.Cause.NONE, GameDeath.cause(SIGNALED, 9, false, true));
        assertEquals("every quit ends with the same signal", GameDeath.Cause.NONE, GameDeath.cause(SIGNALED, 9, true, false));
        assertEquals(GameDeath.Cause.NONE, GameDeath.cause(SIGNALED, 15, false, false));
        assertEquals(GameDeath.Cause.CRASH, GameDeath.cause(CRASH_NATIVE, 11, false, true));
        for (int reason : new int[]{EXIT_SELF, CRASH, ANR, USER_REQUESTED, 0, 13}) {
            assertEquals(GameDeath.Cause.NONE, GameDeath.cause(reason, 0, false, false));
        }
    }
}
