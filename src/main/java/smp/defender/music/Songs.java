package smp.defender.music;

import smp.defender.common.*;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Bukkit;

/** The song library: plugins/DefenderMusic/songs/shared, plus one folder for each player. */
final class Songs {
    static final int LIMIT = 10, SHARED_LIMIT = 200, MAX_MINUTES = 10;
    private static final int MAX_BYTES = 10 << 20;
    private static final Set<String> HOSTS = Set.of("cdn.discordapp.com", "media.discordapp.net");

    /** id is the folder and the file name, such as shared/Song.mp3. owner is null for a song of the server, artist when nobody said who made it. */
    record Song(String id, String name, String owner, String artist) {}

    private final Path root;
    private final Map<String, Integer> lengths = new ConcurrentHashMap<>();
    private final Set<String> measuring = ConcurrentHashMap.newKeySet();
    final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "DefenderSongs"); t.setDaemon(true); return t; });
    private List<Song> all = List.of();
    /** Who made the songs of the server: file name and artist, in songs/credits.properties. */
    private Map<String, String> credits = Map.of();

    Songs(File folder) {
        root = folder.toPath().resolve("songs");
        try { Files.createDirectories(root.resolve("shared")); } catch (IOException e) { throw new UncheckedIOException(e); }
        reload();
    }

    List<Song> all() { return all; }
    Path file(String id) { return root.resolve(id); }
    List<Song> of(UUID player) { return all.stream().filter(s -> s.id().startsWith(player + "/")).toList(); }
    Song find(String id) { return all.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null); }

    void reload() {
        List<Song> found = new ArrayList<>();
        credits = readCredits();
        try (var files = Files.walk(root, 2)) {
            for (Path f : files.filter(Files::isRegularFile).toList()) {
                String folder = f.getParent().getFileName().toString(), file = f.getFileName().toString();
                if (!file.matches("[\\w-]+\\.mp3")) continue;
                String owner = null;
                if (!folder.equals("shared")) {
                    try { owner = Objects.requireNonNullElse(Bukkit.getOfflinePlayer(UUID.fromString(folder)).getName(), "?"); }
                    catch (IllegalArgumentException e) { continue; }
                }
                found.add(new Song(folder + "/" + file, file.substring(0, file.length() - 4).replace('_', ' '), owner, owner == null ? credits.get(file) : null));
            }
        } catch (IOException e) { return; }
        found.sort(Comparator.comparing((Song s) -> s.owner() != null).thenComparing(s -> s.name().toLowerCase(Locale.ROOT)).thenComparing(Song::id));
        all = List.copyOf(found);
    }

    /** Seconds, or -1 while it is still being measured. */
    int length(String id) {
        Integer known = lengths.get(id);
        if (known != null) return known;
        if (measuring.add(id)) worker.execute(() -> {
            try { lengths.put(id, Track.length(Files.readAllBytes(file(id)))); }
            catch (IOException e) { lengths.put(id, 0); }
            finally { measuring.remove(id); }
        });
        return -1;
    }

    static URI checkLink(String link) throws Problem { return Web.check(link, HOSTS, "Send the song as a file in Discord."); }

    /** Call on the worker thread, then reload() on the main thread. */
    void add(UUID player, String name, URI link) throws Problem { save(player, name, Web.get(link, MAX_BYTES, "song")); }

    /** Adds a song for the whole server. Call on the worker thread, then reload() on the main thread. */
    void addShared(String name, String artist, URI link) throws Problem { saveShared(name, artist, Web.get(link, MAX_BYTES, "song")); }

    void saveShared(String name, String artist, byte[] data) throws Problem {
        check(data);
        try {
            Path dir = Files.createDirectories(root.resolve("shared"));
            try (var files = Files.list(dir)) {
                List<String> used = files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".mp3")).toList();
                if (used.stream().anyMatch((name + ".mp3")::equalsIgnoreCase)) throw new Problem("The global library already has a song with that name.");
                if (used.size() >= SHARED_LIMIT) throw new Problem("The global library is full (" + SHARED_LIMIT + " songs).");
            }
            // Written next to it first, so a crash halfway never leaves half a song.
            Path half = dir.resolve(name + ".part");
            Files.write(half, data);
            Files.move(half, dir.resolve(name + ".mp3"));
            credit(name + ".mp3", artist);
        } catch (IOException e) { throw new Problem("The server could not save that song."); }
    }

    private Map<String, String> readCredits() {
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(root.resolve("credits.properties"))) { p.load(in); } catch (IOException | IllegalArgumentException e) { return Map.of(); }
        Map<String, String> all = new TreeMap<>();
        for (String k : p.stringPropertyNames()) all.put(k, p.getProperty(k));
        return all;
    }
    /** artist null forgets it. */
    private synchronized void credit(String file, String artist) throws IOException {
        Properties p = new Properties();
        p.putAll(readCredits());
        if (artist == null) { if (p.remove(file) == null) return; } else p.setProperty(file, artist);
        Path half = root.resolve("credits.new");
        try (Writer out = Files.newBufferedWriter(half)) { p.store(out, "Who made the songs of the server"); }
        Files.move(half, root.resolve("credits.properties"), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void check(byte[] data) throws Problem {
        if (data.length > MAX_BYTES) throw new Problem("That song is too big (10 MB max).");
        int seconds = Track.length(data);
        if (seconds < 1) throw new Problem("That is not an MP3 file.");
        if (seconds > MAX_MINUTES * 60) throw new Problem("That song is too long (" + MAX_MINUTES + " minutes max).");
    }

    void save(UUID player, String name, byte[] data) throws Problem {
        check(data);
        try {
            Path dir = Files.createDirectories(root.resolve(player.toString()));
            Set<String> used = new HashSet<>();
            try (var files = Files.list(dir)) { files.forEach(f -> used.add(f.getFileName().toString().toLowerCase(Locale.ROOT))); }
            if (used.size() >= LIMIT) throw new Problem("You already have " + LIMIT + " songs. Remove one first.");
            String free = name;
            for (int i = 2; used.contains(free.toLowerCase(Locale.ROOT) + ".mp3"); i++) free = name + "_" + i;
            Files.write(dir.resolve(free + ".mp3"), data);
        } catch (IOException e) { throw new Problem("The server could not save that song."); }
    }

    /** What the admin list needs to know about songs. */
    Shelf.Kind kind() {
        return new Shelf.Kind() {
            @Override public String extra(String id) { Song s = find(id); String by = s == null || s.artist() == null ? "" : s.artist(); return length(id) + ";" + by.substring(0, Math.min(40, by.length())); }
            @Override public String keep(String id) { Song s = find(id); return s == null ? null : s.artist(); }
            @Override public void removed(String id) { delete(id); }
            @Override public void restored(String id, String artist) {
                lengths.remove(id);
                if (artist != null) try { credit(id.substring(7), artist); } catch (IOException ignored) { }
                reload();
            }
            @Override public int room(String folder) { return folder.equals("shared") ? SHARED_LIMIT : LIMIT; }
        };
    }

    void delete(String id) {
        lengths.remove(id);
        try {
            Files.deleteIfExists(file(id));
            if (id.startsWith("shared/")) credit(id.substring(7), null);
        } catch (IOException ignored) { }
        reload();
    }
}
