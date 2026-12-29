package app.puntina.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlayersTest {
    @Test
    public void youTubeIsVideoAndYouTubeMusicIsNot() {
        assertTrue(Players.isVideo("com.google.android.youtube", false));
        assertTrue(Players.isVideo("com.google.android.youtube", true));
        assertFalse(Players.isVideo("com.google.android.apps.youtube.music", false));
    }

    @Test
    public void otherAppsAreWhatTheySayTheyAre() {
        assertTrue(Players.isVideo("com.example.films", true));
        assertFalse(Players.isVideo("com.spotify.music", false));
        assertFalse(Players.isVideo("com.example.radio", false));
    }

    @Test
    public void vlcPlaysMusicToo() {
        assertFalse(Players.isVideo("org.videolan.vlc", true));
    }
}
