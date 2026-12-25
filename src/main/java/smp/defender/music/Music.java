package smp.defender.music;

import smp.defender.common.*;
import smp.defender.common.Shelf;   // there is a block with that name too
import java.net.URI;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * The boombox you place and the small player you carry.
 * A boombox is an invisible barrier with a model inside it. Its settings are saved in the chunk, so it still works if the model is lost.
 */
final class Music implements Listener {
    private static final int MOST_PLAYING = 12;
    private static final class Holder implements ScreenHolder {
        final Deck deck; final Object state; final int page; Inventory inv; // page -1 is the player itself
        Holder(Deck deck, Object state, int page) { this.deck = deck; this.state = state; this.page = page; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final DefenderMusic plugin;
    private final Screens screens;
    private final Songs songs;
    private final MusicScreen screen = new MusicScreen();
    private final NamespacedKey boomKey, podKey, yawKey, deckKey;
    private final Map<Location, Deck> boomboxes = new HashMap<>();
    private final Map<UUID, Deck> pods = new HashMap<>();
    private final Map<UUID, String> notes = new HashMap<>();
    private final Headphones headphones;
    private final Shelf shelf;
    /** Boomboxes that look switched on, and the song their neighbours were told about. */
    private final Map<Location, String> lit = new HashMap<>();
    private final ItemStack onLook;
    private int step;

    Music(DefenderMusic plugin, Screens screens) {
        this.plugin = plugin;
        this.screens = screens;
        songs = new Songs(plugin.getDataFolder());
        shelf = ShelfPost.open(plugin, "songs", "song", "mp3", songs.kind());
        headphones = new Headphones(plugin);
        plugin.getServer().getPluginManager().registerEvents(headphones, plugin);
        boomKey = Keys.of("boombox");
        podKey = Keys.of("music_player");
        onLook = make(Material.BARRIER, boomKey, "music_boombox_on", "Boombox");
        yawKey = Keys.of("yaw");
        deckKey = Keys.of("deck");
        ShapedRecipe b = new ShapedRecipe(boomKey, boombox());
        b.shape("III", "NJN", "IRI");
        b.setIngredient('I', Material.IRON_INGOT);
        b.setIngredient('N', Material.NOTE_BLOCK);
        b.setIngredient('J', Material.JUKEBOX);
        b.setIngredient('R', Material.REDSTONE);
        plugin.getServer().addRecipe(b);
        ShapedRecipe p = new ShapedRecipe(podKey, pod());
        p.shape("IGI", "IRI", "INI");
        p.setIngredient('I', Material.IRON_INGOT);
        p.setIngredient('G', Material.GLASS);
        p.setIngredient('R', Material.REDSTONE);
        p.setIngredient('N', Material.NOTE_BLOCK);
        plugin.getServer().addRecipe(p);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
        for (World w : plugin.getServer().getWorlds()) w.getEntitiesByClass(ItemDisplay.class).forEach(this::settle);
    }

    void close() {
        headphones.close();
        boomboxes.values().forEach(d -> { d.stop(); show(d); });
        pods.values().forEach(Deck::stop);
        songs.worker.shutdownNow();
    }

    ItemStack boombox() { return make(Material.BARRIER, boomKey, "music_boombox", "Boombox", "Place it and right-click to play music", "Punch it to pick it up"); }
    ItemStack pod() { return make(Material.PAPER, podKey, "music_pod", "Music Player", "Right-click to play music", "Only you can hear it"); }

    private static ItemStack make(Material type, NamespacedKey key, String model, String name, String... lore) {
        ItemStack i = new ItemStack(type);
        ItemMeta m = i.getItemMeta();
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        m.setItemModel(new NamespacedKey("stalin", model));
        m.itemName(Component.text(name, NamedTextColor.GOLD));
        m.lore(Arrays.stream(lore).map(l -> (Component) Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
        m.setMaxStackSize(1);
        m.setRarity(ItemRarity.COMMON);
        i.setItemMeta(m);
        return i;
    }

    private static boolean is(ItemStack i, NamespacedKey key) {
        return i != null && i.hasItemMeta() && i.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private void later(Runnable r) { if (plugin.isEnabled()) plugin.getServer().getScheduler().runTask(plugin, r); }

    // ---- the boombox block

    /** Where the chunk keeps this boombox: the way it faces, then its settings. */
    private NamespacedKey spot(Block b) { return Keys.of("boombox_" + (b.getX() & 15) + "_" + b.getY() + "_" + (b.getZ() & 15)); }
    private String saved(Block b) { return b.getChunk().getPersistentDataContainer().get(spot(b), PersistentDataType.STRING); }
    private boolean isBoombox(Block b) { return b.getType() == Material.BARRIER && saved(b) != null; }
    private boolean isModel(Entity e) { return e instanceof ItemDisplay && e.getPersistentDataContainer().has(boomKey, PersistentDataType.BYTE); }
    /** A model that was just loaded: gone if its boombox is, and never left looking switched on by a crash. */
    private void settle(Entity e) {
        if (!isModel(e)) return;
        Block b = e.getLocation().getBlock();
        if (!isBoombox(b)) { e.remove(); return; }
        Deck d = boomboxes.get(b.getLocation());
        ((ItemDisplay) e).setItemStack(d != null && d.playing() ? onLook : boombox());
    }
    private Collection<Entity> models(Block b) { return b.getWorld().getNearbyEntities(b.getLocation().add(0.5, 0.5, 0.5), 0.3, 0.3, 0.3, this::isModel); }

    private void showModel(Block b, float yaw) {
        b.getWorld().spawn(b.getLocation().add(0.5, 0.5, 0.5), ItemDisplay.class, d -> {
            d.setItemStack(lit.containsKey(b.getLocation()) ? onLook : boombox());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setRotation(yaw, 0);
            d.getPersistentDataContainer().set(boomKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    /** Switches the look on or off. The moving itself is in the texture pack, so a playing boombox costs the server nothing. */
    private void show(Deck d) {
        if (d.place == null) return;
        boolean on = d.playing();
        String told = lit.get(d.place);
        if (on == (told != null) && (!on || told.equals(d.song))) return;
        if (on) lit.put(d.place, d.song); else lit.remove(d.place);
        if (on != (told != null)) for (Entity e : models(d.place.getBlock())) ((ItemDisplay) e).setItemStack(on ? onLook : boombox());
        if (on && songs.find(d.song) instanceof Songs.Song s) for (Player p : near(d)) p.sendActionBar(Component.text("Now playing: " + s.name(), NamedTextColor.GOLD));
    }

    private List<Player> near(Deck d) { return d.place.getWorld().getPlayers().stream().filter(p -> p.getLocation().distanceSquared(d.place) < 16 * 16).toList(); }

    /** One music note a second, only for players close by, and none while the server is working hard. */
    private void note(Deck d) {
        var r = java.util.concurrent.ThreadLocalRandom.current();
        Location at = d.place.clone().add(r.nextDouble(0.2, 0.8), 1.1, r.nextDouble(0.2, 0.8));
        for (Player p : near(d)) p.spawnParticle(Particle.NOTE, at, 0, r.nextInt(25) / 24.0, 0, 0, 1);
    }

    /** A tick may take 50 ms before everybody lags. */
    private boolean slow() { return plugin.getServer().getAverageTickTime() > 40; }

    private void save(Deck d) {
        if (d.place != null) {
            Block b = d.place.getBlock();
            String old = saved(b);
            if (old != null) b.getChunk().getPersistentDataContainer().set(spot(b), PersistentDataType.STRING, old.substring(0, old.indexOf(';') + 1) + d.save());
        } else if (plugin.getServer().getPlayer(d.listener) instanceof Player p) p.getPersistentDataContainer().set(deckKey, PersistentDataType.STRING, d.save());
    }

    private Deck deck(Block b) {
        return boomboxes.computeIfAbsent(b.getLocation(), at -> { String s = saved(b); return new Deck(plugin, songs, at, null, s.substring(s.indexOf(';') + 1)); });
    }

    private Deck deck(Player p) {
        return pods.computeIfAbsent(p.getUniqueId(), id -> new Deck(plugin, songs, null, id, p.getPersistentDataContainer().get(deckKey, PersistentDataType.STRING)));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void onPlace(BlockPlaceEvent e) {
        if (!is(e.getItemInHand(), boomKey)) return;
        Block b = e.getBlockPlaced();
        float yaw = b.getLocation().setDirection(e.getPlayer().getFacing().getOppositeFace().getDirection()).getYaw();
        later(() -> {
            if (b.getType() != Material.BARRIER) return;
            models(b).forEach(Entity::remove);
            b.getChunk().getPersistentDataContainer().set(spot(b), PersistentDataType.STRING, yaw + ";");
            showModel(b, yaw);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!isBoombox(b)) return;
        Deck d = boomboxes.remove(b.getLocation());
        if (d != null) d.stop();
        lit.remove(b.getLocation());
        models(b).forEach(Entity::remove);
        b.getChunk().getPersistentDataContainer().remove(spot(b));
        if (e.getPlayer().getGameMode() != GameMode.CREATIVE) b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.3, 0.5), boombox());
    }

    @EventHandler public void onLoad(EntitiesLoadEvent e) { e.getEntities().forEach(this::settle); }
    @EventHandler public void onExplode(EntityExplodeEvent e) { e.blockList().removeIf(this::isBoombox); }
    @EventHandler public void onExplode(BlockExplodeEvent e) { e.blockList().removeIf(this::isBoombox); }

    @EventHandler(priority = EventPriority.LOWEST) public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && p.getGameMode() == GameMode.SURVIVAL && isBoombox(b)) {
            // A barrier cannot be mined, so a punch picks it up. Other plugins can still say no.
            e.setCancelled(true);
            later(() -> { if (isBoombox(b) && new BlockBreakEvent(b, p).callEvent()) b.setType(Material.AIR); });
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK && isBoombox(b) && !(p.isSneaking() && e.getItem() != null)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) later(() -> {
                if (!p.isOnline() || !isBoombox(b)) return;
                if (models(b).isEmpty()) showModel(b, Float.parseFloat(saved(b).substring(0, saved(b).indexOf(';'))));
                notes.remove(p.getUniqueId());
                open(p, deck(b), -1);
            });
        } else if (e.getAction().isRightClick() && is(e.getItem(), podKey)) {
            e.setCancelled(true);
            later(() -> { if (p.isOnline()) { notes.remove(p.getUniqueId()); open(p, deck(p), -1); } });
        }
    }

    /** The small player is paper underneath and the boombox a barrier, so neither may be crafted with. */
    @EventHandler public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack i : e.getInventory().getMatrix()) if (is(i, podKey) || is(i, boomKey)) { e.getInventory().setResult(null); return; }
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) { e.getPlayer().discoverRecipe(boomKey); e.getPlayer().discoverRecipe(podKey); }
    @EventHandler public void onQuit(PlayerQuitEvent e) {
        notes.remove(e.getPlayer().getUniqueId());
        Deck d = pods.remove(e.getPlayer().getUniqueId());
        if (d != null) d.stop();
    }

    /** Stops players that are gone and redraws open screens, once a second. */
    private void tick() {
        step++;
        boomboxes.entrySet().removeIf(e -> {
            Location at = e.getKey();
            if (at.isWorldLoaded() && at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4) && isBoombox(at.getBlock())) return false;
            e.getValue().stop();
            lit.remove(at);
            return true;
        });
        boolean calm = !slow();
        for (Deck d : boomboxes.values()) { show(d); if (calm && d.playing()) note(d); }
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Deck mine = pods.get(p.getUniqueId());
            boolean has = mine == null || carries(p);
            if (!has) mine.stop();
            headphones.set(p, mine != null && mine.playing());
            if (!(p.getOpenInventory().getTopInventory().getHolder(false) instanceof Holder h)) continue;
            if (h.deck.place != null ? boomboxes.get(h.deck.place) != h.deck : !has) p.closeInventory();
            else if (!state(p, h.deck, h.page).equals(h.state)) open(p, h.deck, h.page);
        }
    }

    private boolean carries(Player p) {
        if (is(p.getItemOnCursor(), podKey)) return true;
        for (ItemStack i : p.getInventory().getContents()) if (is(i, podKey)) return true;
        return false;
    }

    // ---- the screens

    private int pages() { return Math.max(1, (songs.all().size() + MusicScreen.ROWS - 1) / MusicScreen.ROWS); }

    private Object state(Player p, Deck d, int page) {
        if (page >= 0) {
            int at = Math.min(page, pages() - 1);
            return new MusicScreen.Library(songs.all().stream().skip((long) at * MusicScreen.ROWS).limit(MusicScreen.ROWS)
                .map(s -> new MusicScreen.Line(s.name(), songs.length(s.id()), s.id().equals(d.song))).toList(), at, pages(), songs.of(p.getUniqueId()).size());
        }
        Songs.Song s = songs.find(d.song);
        return new MusicScreen.State(s == null ? null : s.name(), s == null ? null : s.owner() != null ? s.owner() : s.artist(), d.playing(), d.seconds(), s == null ? 0 : songs.length(s.id()),
            d.shuffle, d.repeat, d.volume, d.bass, d.range, d.place == null, d.playing() ? step : 0, notes.get(p.getUniqueId()));
    }

    private void open(Player p, Deck d, int page) {
        Object state = state(p, d, page);
        Holder h = new Holder(d, state, page);
        h.inv = plugin.getServer().createInventory(h, 54, state instanceof MusicScreen.Library l ? screen.draw(l) : screen.draw((MusicScreen.State) state));
        screens.show(p, h.inv);
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Holder h)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 27 || slot >= 81 || e.getClick() == ClickType.DOUBLE_CLICK || !(e.getWhoClicked() instanceof Player p)) return;
        later(() -> press(p, h.deck, h.page, slot / 9 - 3, slot % 9));
    }

    private void press(Player p, Deck d, int page, int row, int col) {
        if (!p.isOnline() || (d.place != null ? boomboxes.get(d.place) != d : pods.get(p.getUniqueId()) != d || !carries(p))) return;
        String note = null;
        if (page >= 0) {
            int at = Math.min(page, pages() - 1);
            if (row < MusicScreen.ROWS) {
                int i = at * MusicScreen.ROWS + row;
                if (i >= songs.all().size()) return;
                note = busy(d) ? slow() ? "Server is busy" : "Too many playing" : d.play(songs.all().get(i).id(), true);
                page = -1;
            } else if (col < 2) page = Math.floorMod(at - 1, pages());
            else if (col > 6) page = (at + 1) % pages();
            else page = -1;
        } else if (row == 0) {
            if (!(d.playing() && col >= 3 && col <= 5) && busy(d)) note = slow() ? "Server is busy" : "Too many playing";
            else note = col < 3 ? d.back() : col < 6 ? d.toggle() : d.next();
        } else if (row == 1) { if (col < 4) d.shuffle ^= true; else d.repeat ^= true; }
        else if (row == 2) page = 0;
        else {
            int by = col == 2 ? -1 : col == 8 ? 1 : 0;
            if (by == 0 || row == 5 && d.place == null) return;
            if (row == 3) d.volume = Math.clamp(d.volume + by, 0, 10);
            else if (row == 4) d.bass = Math.clamp(d.bass + by, 0, 10);
            else { d.range = Math.clamp(d.range + by, 1, 10); note = d.blocks() + " blocks far"; }
            d.apply();
        }
        Screens.click(p);
        if (d.place == null) headphones.set(p, d.playing()); else show(d);
        if (note == null) notes.remove(p.getUniqueId()); else notes.put(p.getUniqueId(), note);
        save(d);
        open(p, d, page);
    }

    /** Keeps the server from playing too many songs at the same time. */
    private boolean busy(Deck d) {
        if (d.playing()) return false;
        if (slow()) return true;
        return boomboxes.values().stream().filter(Deck::playing).count() + pods.values().stream().filter(Deck::playing).count() >= MOST_PLAYING;
    }

    // ---- /boombox, /musicplayer and /song

    boolean give(CommandSender s, String[] args, ItemStack item, String name) {
        Player to = args.length > 0 ? plugin.getServer().getPlayerExact(args[0]) : s instanceof Player p ? p : null;
        if (to == null) { s.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
        for (ItemStack left : to.getInventory().addItem(item).values()) to.getWorld().dropItem(to.getLocation(), left);
        s.sendMessage(Component.text("Gave a " + name + " to " + to.getName(), NamedTextColor.GREEN));
        return true;
    }

    boolean song(CommandSender s, String[] args, Inbox inbox) {
        boolean boss = s.hasPermission("defender.songs");
        if (boss && inbox.command(s, args)) return true;
        String what = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (what.equals("add") && args.length == 4 && boss) { add(s, args[1], args[2], args[3], inbox); return true; }
        // Only the Discord bot uses these two: song global <name> <artist> part:<code> <who>, and song admin ...
        if (what.equals("global") && (args.length == 4 || args.length == 5) && boss) { addGlobal(s, args[1], args[2], args[3], args.length == 5 ? args[4] : "?", inbox); return true; }
        if (what.equals("admin") && boss) {
            String answer = shelf.answer(Arrays.copyOfRange(args, 1, args.length));
            s.sendMessage(Component.text(answer == null ? "FAIL Use /library in Discord." : answer));
            return true;
        }
        if (what.equals("reload") && boss) { songs.reload(); s.sendMessage(Component.text(songs.all().size() + " songs in the library.", NamedTextColor.GREEN)); return true; }
        if (what.equals("remove") && args.length > 1) {
            String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).replace('_', ' ');
            String mine = s instanceof Player p ? p.getUniqueId() + "/" : null;
            for (Songs.Song x : songs.all()) if (x.name().equalsIgnoreCase(name) && (boss || mine != null && x.id().startsWith(mine))) {
                // What an admin takes away from somebody else can be brought back.
                if (mine != null && x.id().startsWith(mine)) songs.delete(x.id());
                else if (shelf.answer("remove", x.id(), s.getName()) instanceof String a && a.startsWith("FAIL ")) { s.sendMessage(Component.text(a.substring(5), NamedTextColor.RED)); return true; }
                s.sendMessage(Component.text("Removed " + x.name() + ".", NamedTextColor.GREEN));
                return true;
            }
            s.sendMessage(Component.text("You have no song called " + name + ".", NamedTextColor.RED));
            return true;
        }
        s.sendMessage(Component.text("Songs: " + (songs.all().isEmpty() ? "none" : String.join(", ", songs.all().stream().map(Songs.Song::name).toList())), NamedTextColor.AQUA));
        s.sendMessage(Component.text("Add yours with /song in Discord. Remove one with /song remove <name>", NamedTextColor.GRAY));
        return true;
    }

    private void addGlobal(CommandSender s, String rawName, String rawArtist, String arg, String by, Inbox inbox) {
        String link = inbox.link(arg), name = Web.cleanName(rawName), artist = rawArtist.replace('_', ' ').replaceAll("[^A-Za-z0-9 .&-]", "").trim();
        try {
            if (name.isEmpty()) throw new Problem("The name needs letters or numbers.");
            if (artist.isEmpty() || artist.length() > 24) throw new Problem("Say who made the song, with at most 24 letters.");
            URI uri = Songs.checkLink(link);
            songs.worker.execute(() -> {
                String problem = null;
                try { songs.addShared(name, artist, uri); }
                catch (Problem e) { problem = e.getMessage(); }
                catch (RuntimeException e) { problem = "Something went wrong with that song."; plugin.getLogger().warning("Global song failed: " + e); }
                String result = problem;
                later(() -> {
                    songs.reload();
                    inbox.finish(arg, result);
                    if (result == null) shelf.added("shared/" + name + ".mp3", by);
                    if (result == null) plugin.getLogger().info("Global song added: " + name + " by " + artist + ", from " + Shelf.who(by)); else plugin.getLogger().warning("Global song " + name + ": " + result);
                });
            });
            s.sendMessage(Component.text("Sent " + name + " to the global library.", NamedTextColor.GREEN));
        } catch (Problem e) { s.sendMessage(Component.text(e.getMessage(), NamedTextColor.RED)); }
    }

    private void add(CommandSender s, String who, String rawName, String arg, Inbox inbox) {
        String link = inbox.link(arg), name = Web.cleanName(rawName);
        OfflinePlayer owner = plugin.getServer().getOfflinePlayerIfCached(who);
        if (owner == null) { s.sendMessage(Component.text(who + " has never joined this server.", NamedTextColor.RED)); return; }
        UUID id = owner.getUniqueId();
        try {
            if (name.isEmpty()) throw new Problem("The name needs letters or numbers.");
            if (songs.of(id).size() >= Songs.LIMIT) throw new Problem("You already have " + Songs.LIMIT + " songs. Use /song remove in game first.");
            URI uri = Songs.checkLink(link);
            songs.worker.execute(() -> {
                String problem = null;
                try { songs.add(id, name, uri); }
                catch (Problem e) { problem = e.getMessage(); }
                catch (RuntimeException e) { problem = "Something went wrong with that song."; plugin.getLogger().warning("Song failed: " + e); }
                String result = problem;
                later(() -> {
                    songs.reload();
                    inbox.finish(arg, result);
                    if (result != null) plugin.getLogger().warning("Song " + name + " for " + who + ": " + result);
                    if (plugin.getServer().getPlayer(id) instanceof Player p) p.sendMessage(result == null ? Component.text("Your song \"" + name.replace('_', ' ') + "\" is in the library!", NamedTextColor.GREEN)
                        : Component.text("Song \"" + name + "\" did not work: " + result, NamedTextColor.RED));
                });
            });
            s.sendMessage(Component.text("Sent " + name + " to the library.", NamedTextColor.GREEN));
        } catch (Problem e) { s.sendMessage(Component.text(e.getMessage(), NamedTextColor.RED)); }
    }
}
