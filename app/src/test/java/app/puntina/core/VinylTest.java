package app.puntina.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VinylTest {
    /** A cover made of upright stripes: colour, share of the width, colour, share... */
    private static float hue(Object... stripes) {
        int[] px = new int[100 * 100];
        for (int i = 0; i < px.length; i++) {
            int x = i % 100, k = 0;
            while (k < stripes.length - 2 && x >= (int) stripes[k + 1]) {
                x -= (int) stripes[k + 1];
                k += 2;
            }
            px[i] = (int) stripes[k];
        }
        return new Cover(px, 100, 100).vinyl().hue * 360;
    }

    @Test
    public void blackAndWhiteGetsAmber() {
        assertEquals(23, hue(0x111111, 60, 0xE8E8E8, 40), 1);
        assertEquals(23, hue(0x000000, 100), 1);
    }

    @Test
    public void touchOfColourOnGreyGivesItsOwnColour() {
        assertEquals(0, hue(0x222222, 90, 0xD02020, 10), 3);
        assertEquals(220, hue(0xEEEEEE, 88, 0x1050D0, 12), 6);
    }

    @Test
    public void secondColourOfTheCoverIsPreferred() {
        assertEquals(10, hue(0x1E7A4A, 90, 0xFF7F66, 10), 6);  // coral flower among leaves
        assertEquals(222, hue(0xD6426A, 70, 0x1D4FA1, 30), 8); // blue sea under a pink sky
    }

    @Test
    public void singleColourGetsItsOpposite() {
        assertEquals(210, hue(0xE07010, 100), 8);
        assertEquals(23, hue(0x1080C0, 100), 8);
    }

    @Test
    public void neverMuddyYellowGreen() {
        for (int h = 0; h < 360; h += 5) {
            float got = new Vinyl(h / 360f, 0.8f).hue * 360;
            assertTrue(h + " gave " + got, got <= 46.1f || got >= 91.9f);
        }
    }

    @Test
    public void artistIsReadableOnBlackInEveryColour() {
        for (int h = 0; h < 360; h += 5) {
            int c = new Vinyl(h / 360f, 0.88f).text;
            double[] v = {(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0};
            for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
            double light = 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
            assertTrue("hue " + h + " " + light, (light + 0.05) / 0.053 > 7);
        }
    }

    @Test
    public void knownPressingIsFoundHoweverItIsWritten() {
        assertNotNull(Vinyl.pressing("A$AP Rocky", "LONG.LIVE.A$AP (Deluxe Version)"));
        assertNotNull(Vinyl.pressing("ASAP Rocky, Skepta", "Long Live ASAP"));
        assertEquals(23, Vinyl.pressing("A$AP Rocky", "LONG.LIVE.A$AP").hue * 360, 0.5f);
        assertNull(Vinyl.pressing("A$AP Rocky", "TESTING"));
        assertNull(Vinyl.pressing("Qualcun altro", "LONG.LIVE.A$AP"));
        assertNull(Vinyl.pressing("", null));
    }
}
