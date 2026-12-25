package smp.defender.music;

import smp.defender.common.*;
import java.util.List;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

/** Draws the music player and its song library. */
final class MusicScreen extends Canvas {
    private static final Key[] LINES = new Key[9];
    static { for (int i = 0; i < 9; i++) LINES[i] = Key.key("stalin", "music_l" + (i + 1)); }
    private static final TextColor WHITE = TextColor.color(0xFFFFFF), INK = TextColor.color(0x3C1E05), RED = TextColor.color(0xB22626), GREEN = TextColor.color(0x309646), BLUE = TextColor.color(0x3C5AAA);
    static final int ROWS = 5;

    /** song is null when nothing was picked. step changes every second and moves the picture. */
    record State(String song, String owner, boolean playing, int seconds, int length, boolean shuffle, boolean repeat,
                 int volume, int bass, int range, boolean onlyMe, int step, String note) {}
    record Line(String name, int length, boolean on) {}
    record Library(List<Line> lines, int page, int pages, int yours) {}

    MusicScreen() { super("/music.properties", Key.key("stalin", "music_ui")); }

    static String time(int s) { return s < 0 ? "-:--" : s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60; }

    Component draw(State s) {
        begin();
        art("bg", 0, WHITE);
        art("spin" + s.step() % 4, 14, WHITE);
        text(cut(s.song() == null ? "Pick a song" : s.song(), 96), 66, LINES[0], 1, INK);
        String second = s.note() != null ? s.note() : s.song() == null ? "in the library" : s.owner() == null ? "Server library" : "by " + s.owner();
        text(cut(second, 96), 66, LINES[1], 1, s.note() != null ? RED : INK);
        // Not measured from the sound: the bars just dance while a song is playing.
        for (int i = 0; i < 16; i++) {
            int h = !s.playing() ? 1 : 1 + Math.floorMod((s.step() * 31 + i * 17) * 0x9E3779B9 >>> 7, 14);
            art("eq" + h, 66 + i * 6, h > 10 ? RED : INK);
        }
        if (s.length() > 0) bar("time", 66, Math.min(56, 56 * s.seconds() / s.length()), INK);
        text(time(s.seconds()), 126, LINES[3], 1, INK);
        if (s.playing()) art("pause", 61, WHITE);
        if (s.shuffle()) art("shuffle", 7, WHITE);
        if (s.repeat()) art("repeat", 79, WHITE);
        blocks("vol", s.volume(), GREEN);
        blocks("bass", s.bass(), RED);
        if (s.onlyMe()) art("private", 7, WHITE); else blocks("range", s.range(), BLUE);
        return end();
    }

    Component draw(Library l) {
        begin();
        art("lib", 0, WHITE);
        text("SONG LIBRARY", 88 - width("SONG LIBRARY", 1) / 2, LINES[0], 1, INK);
        text(l.lines().isEmpty() ? "No songs yet" : "Click a song to play it", 14, LINES[1], 1, INK);
        text("Yours: " + l.yours() + " of " + Songs.LIMIT, 14, LINES[2], 1, INK);
        text("Page " + (l.page() + 1) + " of " + l.pages(), 14, LINES[3], 1, INK);
        for (int i = 0; i < l.lines().size(); i++) {
            Line x = l.lines().get(i);
            art((x.on() ? "on" : "row") + i, 7, WHITE);
            text(cut(x.name(), 115), 13, LINES[4 + i], 1, WHITE);
            String t = time(x.length());
            text(t, 164 - width(t, 1), LINES[4 + i], 1, WHITE);
        }
        return end();
    }

    private void blocks(String name, int n, TextColor c) { for (int i = 0; i < n; i++) art(name, 66 + i * 8, c); }

    private String cut(String s, int max) {
        s = s.replaceAll("[^ -~]", "?");
        while (width(s, 1) > max) s = s.substring(0, s.length() - 1);
        return s;
    }
}
