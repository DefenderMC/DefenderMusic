package smp.defender.music;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.audiochannel.*;
import de.maxhenkel.voicechat.api.opus.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** One music player: its settings and the song it is on. Main thread only, except the sound itself. */
final class Deck {
    /** Exactly one of them is set: a boombox has a place, a small player has a listener. */
    final Location place; final UUID listener;
    private final DefenderMusic plugin;
    private final Songs songs;
    int volume = 5, bass = 3, range = 3;
    boolean shuffle, repeat;
    String song = "";
    private final Deque<String> history = new ArrayDeque<>();
    private Track track;
    private AudioPlayer player;
    private int broken;

    Deck(DefenderMusic plugin, Songs songs, Location place, UUID listener, String saved) {
        this.plugin = plugin; this.songs = songs; this.place = place; this.listener = listener;
        if (saved == null) return;
        String[] a = saved.split(",", 6);
        try {
            int v = Integer.parseInt(a[0]), b = Integer.parseInt(a[1]), r = Integer.parseInt(a[2]);
            volume = Math.clamp(v, 0, 10); bass = Math.clamp(b, 0, 10); range = Math.clamp(r, 1, 10);
            shuffle = a[3].equals("1"); repeat = a[4].equals("1"); song = a[5];
        } catch (RuntimeException ignored) { /* keep the normal settings */ }
    }

    String save() { return volume + "," + bass + "," + range + "," + (shuffle ? 1 : 0) + "," + (repeat ? 1 : 0) + "," + song; }

    boolean playing() { return player != null; }
    int seconds() { return track == null ? 0 : track.seconds(); }
    int blocks() { return range * 8; }

    void apply() {
        if (track != null) track.set(volume, bass);
        if (channel instanceof LocationalAudioChannel c) c.setDistance(blocks());
    }

    /** These return a short note for the screen when it did not work, or null. */
    String toggle() {
        if (playing()) { pause(); return null; }
        if (track != null) return start();
        if (songs.find(song) == null) return songs.all().isEmpty() ? "No songs yet" : play(songs.all().getFirst().id(), false);
        return play(song, false);
    }

    String play(String id, boolean remember) {
        if (remember && !song.isEmpty() && !song.equals(id)) { history.push(song); while (history.size() > 50) history.removeLast(); }
        stop();
        song = id;
        try { track = new Track(songs.file(id)); } catch (IOException e) { return "Song is gone"; }
        track.set(volume, bass);
        return start();
    }

    String next() {
        List<Songs.Song> all = songs.all();
        if (all.isEmpty()) { stop(); return "No songs yet"; }
        int i = all.indexOf(songs.find(song));
        int to = shuffle && all.size() > 1 ? (Math.max(i, 0) + 1 + ThreadLocalRandom.current().nextInt(all.size() - 1)) % all.size() : (i + 1) % all.size();
        return play(all.get(to).id(), true);
    }

    /** Goes back to the start of the song, or to the one before when it has only just begun. */
    String back() {
        List<Songs.Song> all = songs.all();
        if (all.isEmpty()) { stop(); return "No songs yet"; }
        if (seconds() > 4 && songs.find(song) != null) return play(song, false);
        while (!history.isEmpty()) { String old = history.pop(); if (songs.find(old) != null) return play(old, false); }
        return play(all.get(Math.floorMod(all.indexOf(songs.find(song)) - 1, all.size())).id(), false);
    }

    private AudioChannel channel;

    private String start() {
        VoicechatServerApi api = plugin.voice().api();
        if (api == null) return "Voice chat is off";
        if (place != null) {
            LocationalAudioChannel c = api.createLocationalAudioChannel(UUID.randomUUID(), api.fromServerLevel(place.getWorld()),
                api.createPosition(place.getX() + 0.5, place.getY() + 0.5, place.getZ() + 0.5));
            if (c == null) return "Voice chat is off";
            c.setDistance(blocks());
            channel = c;
        } else {
            Player p = plugin.getServer().getPlayer(listener);
            VoicechatConnection to = api.getConnectionOf(listener);
            if (p == null || to == null || !to.isConnected()) return "Voice is off";
            StaticAudioChannel c = api.createStaticAudioChannel(UUID.randomUUID(), api.fromServerLevel(p.getWorld()), to);
            if (c == null) return "Voice is off";
            c.setBypassGroupIsolation(true);
            channel = c;
        }
        channel.setCategory(Voice.CATEGORY);
        Track mine = track;
        OpusEncoder encoder = api.createEncoder(OpusEncoderMode.AUDIO);
        AudioPlayer made = api.createAudioPlayer(channel, encoder, mine::next);
        made.setOnStopped(() -> {
            if (!encoder.isClosed()) encoder.close();
            if (mine.ended() && plugin.isEnabled()) plugin.getServer().getScheduler().runTask(plugin, () -> finished(made, mine));
        });
        player = made;
        made.startPlaying();
        return null;
    }

    private void finished(AudioPlayer which, Track mine) {
        if (player != which) return;
        // Several broken songs in a row would jump around forever.
        broken = mine.silent() ? broken + 1 : 0;
        if (broken > 3) { broken = 0; stop(); return; }
        if (repeat && !mine.silent() && songs.find(song) != null) play(song, false); else next();
    }

    private void pause() {
        AudioPlayer old = player;
        player = null;
        channel = null;
        if (old != null) old.stopPlaying();
    }

    void stop() {
        pause();
        if (track != null) track.close();
        track = null;
    }
}
