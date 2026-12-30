package io.britannia1066.client.mixin;

import io.britannia1066.client.RegionalMusic;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.MusicInstance;
import net.minecraft.client.sound.MusicTracker;
import net.minecraft.client.sound.SoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Select a single music instance per song, never layer another player over vanilla. */
@Mixin(MusicTracker.class)
public abstract class RegionalMusicMixin {
    @Shadow private SoundInstance current;
    @Shadow private int timeUntilNextSong;
    @Unique private boolean britannia$active;
    @Unique private MusicInstance britannia$selected;
    @Redirect(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/client/MinecraftClient;getMusicInstance()Lnet/minecraft/client/sound/MusicInstance;"))
    private MusicInstance britannia$regional(MinecraftClient client){
        MusicInstance vanilla=client.getMusicInstance();
        boolean active=RegionalMusic.active(client);
        if(active!=britannia$active){
            if(current!=null){client.getSoundManager().stop(current);current=null;}
            britannia$active=active;britannia$selected=null;
            timeUntilNextSong=active?20:0;
        }
        if(!active)return vanilla;
        // Keep today's song playing through location/day changes. Re-select at
        // each subsequent playback boundary, using the latest local context.
        if(current!=null&&britannia$selected!=null)return britannia$selected;
        if(current==null){
            timeUntilNextSong=Math.min(timeUntilNextSong,900);
            // Re-evaluate just before start, not on each frame or while playing.
            if(britannia$selected==null||timeUntilNextSong<=1)
                britannia$selected=RegionalMusic.choose(client,vanilla);
        }
        return britannia$selected==null?vanilla:britannia$selected;
    }
}
