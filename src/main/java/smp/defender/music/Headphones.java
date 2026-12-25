package smp.defender.music;

import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffectType;

/**
 * Headphones for players who listen to their own music player.
 * They are only a picture sent to other players' games, so the real helmet stays on and nothing can be taken or lost.
 */
final class Headphones implements Listener {
    private final DefenderMusic plugin;
    private final ItemStack look = new ItemStack(Material.PAPER);
    private final Set<UUID> wearing = new HashSet<>();

    Headphones(DefenderMusic plugin) {
        this.plugin = plugin;
        ItemMeta m = look.getItemMeta();
        m.setItemModel(new NamespacedKey("stalin", "music_headphones"));
        m.itemName(Component.text("Headphones"));
        look.setItemMeta(m);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::notes, 10, 10);
    }

    /** Call often: the game shows the real helmet again whenever it changes. */
    void set(Player p, boolean on) {
        if (on && !p.isDead()) { wearing.add(p.getUniqueId()); show(p, look, p.getGameMode() != GameMode.CREATIVE); }
        else if (wearing.remove(p.getUniqueId())) show(p, helmet(p), true);
    }

    void close() { for (UUID id : List.copyOf(wearing)) if (plugin.getServer().getPlayer(id) instanceof Player p) set(p, false); }

    private static ItemStack helmet(Player p) { return Objects.requireNonNullElseGet(p.getInventory().getHelmet(), () -> new ItemStack(Material.AIR)); }

    /** In creative the player's own game decides what is in the inventory, so it must never see the fake item. */
    private static void show(Player p, ItemStack item, boolean self) {
        for (Player viewer : p.getTrackedBy()) if (viewer != p) viewer.sendEquipmentChange(p, EquipmentSlot.HEAD, item);
        if (self) p.sendEquipmentChange(p, EquipmentSlot.HEAD, item);
    }

    private void notes() {
        var r = ThreadLocalRandom.current();
        for (UUID id : wearing) {
            if (!(plugin.getServer().getPlayer(id) instanceof Player p) || p.isSneaking() || p.getGameMode() == GameMode.SPECTATOR || p.hasPotionEffect(PotionEffectType.INVISIBILITY)) continue;
            // With a count of 0 the first number picks the colour of the note.
            p.getWorld().spawnParticle(Particle.NOTE, p.getEyeLocation().add(r.nextDouble(-0.5, 0.5), 0.75, r.nextDouble(-0.5, 0.5)), 0, r.nextInt(25) / 24.0, 0, 0, 1);
        }
    }

    /** Someone just came close enough to see this player. */
    @EventHandler public void onTrack(PlayerTrackEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !wearing.contains(p.getUniqueId())) return;
        Player viewer = e.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (viewer.isOnline() && p.isOnline() && wearing.contains(p.getUniqueId())) viewer.sendEquipmentChange(p, EquipmentSlot.HEAD, look);
        }, 2);
    }

    /** Before creative starts, the player's own game must get the real helmet back. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onMode(PlayerGameModeChangeEvent e) {
        if (e.getNewGameMode() == GameMode.CREATIVE && wearing.contains(e.getPlayer().getUniqueId())) e.getPlayer().sendEquipmentChange(e.getPlayer(), EquipmentSlot.HEAD, helmet(e.getPlayer()));
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { wearing.remove(e.getPlayer().getUniqueId()); }
}
