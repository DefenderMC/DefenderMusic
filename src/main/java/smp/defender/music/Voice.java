package smp.defender.music;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;

/** The way into Simple Voice Chat, which carries the music. */
final class Voice implements VoicechatPlugin {
    static final String CATEGORY = "stalin_music";
    private volatile VoicechatServerApi api;

    /** Null until voice chat has started. */
    VoicechatServerApi api() { return api; }

    @Override public String getPluginId() { return "defendermusic"; }

    @Override public void registerEvents(EventRegistration reg) {
        reg.registerEvent(VoicechatServerStartedEvent.class, e -> {
            api = e.getVoicechat();
            // Gives music its own volume slider in the voice chat settings.
            api.registerVolumeCategory(api.volumeCategoryBuilder().setId(CATEGORY).setName("Music").setDescription("Boomboxes and music players").build());
        });
    }
}
