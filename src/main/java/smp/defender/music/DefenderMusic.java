package smp.defender.music;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import smp.defender.common.*;

/** Boomboxes, music players and headphones, heard through Simple Voice Chat. */
public final class DefenderMusic extends JavaPlugin {
    private final Inbox inbox = new Inbox();
    private final Voice voice = new Voice();
    private Screens screens;
    private Music music;
    private Recipes recipes;

    Voice voice() { return voice; }

    @Override public void onEnable() {
        if (!OldData.start(this)) return;
        BukkitVoicechatService service = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            getLogger().severe("Simple Voice Chat is not available, music is off.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        OldData.copy(this, "songs");
        service.registerPlugin(voice);
        screens = new Screens(this);
        recipes = new Recipes(this);
        music = new Music(this, screens);
        getServer().getPluginManager().registerEvents(music, this);
    }

    @Override public void onDisable() {
        if (screens != null) screens.close();
        if (music != null) music.close();
    }

    @Override public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        switch (cmd.getName()) {
            case "boombox" -> music.give(s, args, music.boombox(), "boombox");
            case "musicplayer" -> music.give(s, args, music.pod(), "music player");
            case "song" -> music.song(s, args, inbox);
            default -> { if (s instanceof Player p) recipes.open(p, 0); }
        }
        return true;
    }
}
