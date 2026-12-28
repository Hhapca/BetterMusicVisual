package app.puntina.core;

import static app.puntina.core.Presence.State.ASIDE;
import static app.puntina.core.Presence.State.GONE;
import static app.puntina.core.Presence.State.READY;
import static app.puntina.core.Presence.State.SHOWN;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class PresenceTest {
    private final Presence p = new Presence();

    @Before
    public void wakeLockedPhone() {
        p.screenChanged(0, true);
    }

    private Presence.State at(long now) {
        return p.state(now, true, true, true, true, false);
    }

    private Presence.State paused(long now) {
        return p.state(now, true, false, true, true, false);
    }

    @Test
    public void nextButtonDoesNotEvenHideItWhenThePlayerAnswersQuickly() {
        assertEquals(SHOWN, at(5000));
        p.touchedBeside(5000);
        assertEquals(SHOWN, at(5200));
        p.musicMoved(5250);
        for (long t = 5250; t < 20000; t += 100) assertEquals("" + t, SHOWN, at(t));
    }

    @Test
    public void nextButtonBringsItBackWhenThePlayerIsSlow() {
        p.touchedBeside(5000);
        assertEquals(ASIDE, at(6000));
        p.musicMoved(6400);
        assertEquals(SHOWN, at(6400));
        assertEquals(SHOWN, at(9000));
    }

    @Test
    public void pressingNextAgainAndAgainKeepsItInPlace() {
        at(4000);
        for (long t = 5000; t < 15000; t += 1500) {
            p.touchedBeside(t);
            if (t > 5000) assertEquals(SHOWN, at(t + 1000)); // the player takes a second
            p.musicMoved(t + 1000);
            assertEquals(SHOWN, at(t + 1000));
        }
    }

    @Test
    public void comesBackByItselfAfterAnyOtherTouch() {
        p.touchedBeside(5000);
        assertEquals(ASIDE, at(5500));
        assertEquals(ASIDE, at(8990));
        assertEquals(SHOWN, at(9000));
    }

    @Test
    public void staysAsideWhileThePinIsTyped() {
        p.touchedBeside(5000); // swipe up
        for (long t = 5500; t < 20000; t += 2500) {
            assertEquals(ASIDE, at(t));
            p.touchedBeside(t);
            assertEquals(ASIDE, at(t + 2400));
        }
    }

    @Test
    public void songThatEndsByItselfDoesNotDisturbThePin() {
        p.touchedBeside(5000);
        p.musicMoved(8500); // too late to be an answer to that touch
        assertEquals(ASIDE, at(8600));
    }

    @Test
    public void aMusicButtonProvesTheLockScreenIsInFront() {
        p.covered(); // some phones report a window that hides nothing
        assertEquals(READY, at(5000));
        p.touchedBeside(5000);
        p.musicMoved(5300);
        assertEquals(SHOWN, at(5300));
    }

    @Test
    public void cameraAndCallsHideItUntilTheyAreOver() {
        p.touchedBeside(5000);
        p.covered();
        assertEquals(READY, at(30000));
        p.uncovered();
        assertEquals(SHOWN, at(30000));
        assertEquals(READY, p.state(31000, true, true, true, true, true));
        p.covered();
        p.screenChanged(40000, false);
        p.screenChanged(50000, true);
        assertEquals(SHOWN, at(50000));
    }

    @Test
    public void pauseLeavesItThereUntilTheScreenGoesOff() {
        assertEquals(SHOWN, at(5000));
        assertEquals(SHOWN, paused(6000));
        assertEquals(SHOWN, paused(60000));
        assertEquals(SHOWN, at(61000));
        assertEquals(SHOWN, paused(62000));
        p.screenChanged(63000, false);
        assertEquals(GONE, p.state(63000, true, false, true, false, false));
        p.screenChanged(70000, true);
        assertEquals(GONE, paused(70000));
    }

    @Test
    public void pausedMusicDoesNotBringItUp() {
        assertEquals(GONE, paused(5000));
    }

    @Test
    public void goneAsSoonAsThePhoneIsUnlocked() {
        assertEquals(SHOWN, at(5000));
        assertEquals(GONE, p.state(6000, true, true, false, true, false));
        assertEquals(GONE, p.state(7000, true, false, true, true, false)); // locked later, music paused
    }

    @Test
    public void waitsOutOfSightWhileTheScreenIsOff() {
        p.screenChanged(1000, false);
        assertEquals(READY, p.state(1000, true, true, false, false, false)); // not locked yet
        assertEquals(READY, p.state(9000, true, true, true, false, false));
        assertEquals(GONE, p.state(9000, false, true, true, false, false)); // switched off in the app
    }

    @Test
    public void wakingTapIsNotATouchOnTheLockScreen() {
        p.touchedBeside(300);
        assertEquals(SHOWN, at(1000));
    }

    @Test
    public void previewShowsOverAnyScreenUntilATouchBeside() {
        p.preview(5000);
        assertEquals(SHOWN, p.state(6000, true, false, false, true, false));
        p.touchedBeside(7000);
        assertEquals(GONE, p.state(7000, true, false, false, true, false));
    }

    @Test
    public void alwaysLooksAgainWhenSomethingIsDue() {
        assertEquals(-1, p.next(5000));
        p.touchedBeside(5000);
        long now = 5000;
        for (int i = 0; p.next(now) >= 0; i++) {
            now += p.next(now);
            assertTrue(i < 5);
        }
        assertEquals(9000, now);
        assertEquals(SHOWN, at(now));
    }
}
