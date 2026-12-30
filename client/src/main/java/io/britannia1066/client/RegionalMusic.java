package io.britannia1066.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.MusicInstance;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.MusicSound;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

/** The optional personal soundtrack uses Minecraft's own music tracker and volume setting. */
public final class RegionalMusic {
    private static final String NS="britannia_atlas";
    private static final int MIN_DELAY=240,MAX_DELAY=900;
    private RegionalMusic(){}
    public static boolean active(MinecraftClient client){
        return client.player!=null&&client.world!=null&&RealmClient.hud.has("settlement")
            &&client.getResourceManager().getResource(Identifier.of(NS,"sounds/music/the_feast.ogg")).isPresent();
    }
    public static String[] candidates(boolean north,boolean settlement,boolean night){
        if(night)return settlement?new String[]{"the_feast"}:new String[]{"flute_suite"};
        if(!settlement)return new String[]{"a_gift_of_a_thistle"};
        return north?new String[]{"the_skye_boat_song"}:new String[]{"the_banquet","scarborough_fair"};
    }
    public static MusicInstance choose(MinecraftClient client,MusicInstance vanilla){
        // Geography places 54 degrees north at world Z = 780. South-only gaps
        // use the corresponding wilderness/night cues rather than unrelated village music.
        boolean north=client.player.getZ()<=780;
        boolean settlement=!RealmClient.str(RealmClient.hud,"settlement").isEmpty();
        long t=Math.floorMod(client.world.getTimeOfDay(),24000L);
        boolean night=t>=13000&&t<23000;
        ArrayList<String> available=new ArrayList<>();
        for(String track:candidates(north,settlement,night))
            if(client.getResourceManager().getResource(Identifier.of(NS,"sounds/music/"+track+".ogg")).isPresent())available.add(track);
        var rng=ThreadLocalRandom.current();
        if(!available.isEmpty()&&(vanilla.music()==null||rng.nextInt(100)<85)){
            var event=SoundEvent.of(Identifier.of(NS,"music."+available.get(rng.nextInt(available.size()))));
            return new MusicInstance(new MusicSound(RegistryEntry.of(event),MIN_DELAY,MAX_DELAY,false),1f);
        }
        MusicSound original=vanilla.music();
        return original==null?vanilla:new MusicInstance(new MusicSound(original.getSound(),MIN_DELAY,MAX_DELAY,false),vanilla.volume());
    }
}
