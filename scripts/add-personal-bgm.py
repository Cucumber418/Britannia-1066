#!/usr/bin/env python3
"""Add the player's own six songs to an already-built client JAR (private local use)."""
import json, pathlib, shutil, subprocess, sys, tempfile, zipfile
tracks = {
    "A Gift of a Thistle.mp3": "a_gift_of_a_thistle",
    "Flute Suite.mp3": "flute_suite",
    "Scarborough Fair.mp3": "scarborough_fair",
    "The Banquet.mp3": "the_banquet",
    "The Feast.mp3": "the_feast",
    "The Skye Boat Song.mp3": "the_skye_boat_song",
}
if len(sys.argv) != 3:
    sys.exit("Usage: python3 scripts/add-personal-bgm.py bgm.zip britannia1066-client.jar")
source, jar = map(pathlib.Path, sys.argv[1:])
ns = "britannia_atlas"
prefix = f"assets/{ns}/"
with tempfile.TemporaryDirectory() as td, zipfile.ZipFile(source) as archive:
    temp = pathlib.Path(td)
    sound_json = {}
    for original, slug in tracks.items():
        matches = [n for n in archive.namelist() if pathlib.PurePosixPath(n).name == original]
        if len(matches) != 1:
            sys.exit(f"Expected exactly one file named {original}")
        mp3, ogg = temp / original, temp / (slug + ".ogg")
        mp3.write_bytes(archive.read(matches[0]))
        subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y","-i",str(mp3),"-vn","-map_metadata","-1","-c:a","libvorbis","-q:a","5","-ar","44100",str(ogg)],check=True)
        sound_json["music."+slug] = {"sounds":[{"name":ns+":music/"+slug,"stream":True}]}
    # Replacing instead of appending duplicate assets also makes the script idempotent.
    output = temp / "result.jar"
    with zipfile.ZipFile(jar) as old, zipfile.ZipFile(output,"w",zipfile.ZIP_DEFLATED) as new:
        reserved = {prefix+"sounds.json"} | {prefix+"sounds/music/"+slug+".ogg" for slug in tracks.values()}
        for info in old.infolist():
            if info.filename not in reserved:
                new.writestr(info,old.read(info.filename))
        new.writestr(prefix+"sounds.json",json.dumps(sound_json,indent=2))
        for slug in tracks.values():
            new.write(temp / (slug+".ogg"), prefix+"sounds/music/"+slug+".ogg",compress_type=zipfile.ZIP_STORED)
        assert new.testzip() is None
    shutil.copyfile(output,jar)
