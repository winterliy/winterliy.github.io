package winterliy.saehae;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/** A wall of drones that switch on and off to show a film. */
final class Screen extends BukkitRunnable implements Saehae.Running {
    static final int RANGE = 160;
    /** How long the drones hover for someone still fetching the sound. */
    private static final int PATIENCE = 20 * 20;
    private static final int FLIGHT = 50;
    private static final int PER_TICK = 100;
    private static final org.bukkit.Sound[] INSTRUMENTS = {
        org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, org.bukkit.Sound.BLOCK_NOTE_BLOCK_HARP,
        org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASEDRUM,
        org.bukkit.Sound.BLOCK_NOTE_BLOCK_HAT
    };

    private final BlockData on = Material.WHITE_CONCRETE.createBlockData();
    private final BlockData off = Material.AIR.createBlockData();
    private final Location from;
    private final Film film;
    private final Sound sound;
    private final BooleanSupplier soundReady;
    private final Runnable ended;
    private final Location corner;
    private final Vector right;
    private final List<BlockDisplay> drones = new ArrayList<>();
    private final boolean[] lit;
    private int tick;
    private int note;
    private int shown = -1;
    private boolean playing;
    private long started;

    Screen(Location from, Film film, String name, BooleanSupplier soundReady, Runnable ended) {
        this.from = from;
        this.film = film;
        this.soundReady = soundReady;
        this.ended = ended;
        sound = Sound.sound(Key.key("saehae", name), Sound.Source.RECORD, 1, 1);
        lit = new boolean[film.width() * film.height()];
        Vector ahead = Saehae.nearest(from.getYaw()).getDirection();
        right = new Vector(-ahead.getZ(), 0, ahead.getX());
        corner = from.clone()
            .add(ahead.multiply(Math.max(40, film.width() * 1.15)))
            .subtract(right.clone().multiply((film.width() - 1) / 2.0))
            .add(0, film.height() + 7, 0);
        corner.setYaw(0);
        corner.setPitch(0);
    }

    @Override
    public void run() {
        int rising = (lit.length + PER_TICK - 1) / PER_TICK;
        if (tick < rising) {
            for (int i = tick * PER_TICK; i < Math.min(lit.length, (tick + 1) * PER_TICK); i++) {
                Location pad = place(i);
                pad.setY(from.getY() + 1);
                drones.add(Saehae.drone(pad, FLIGHT));
                lit[i] = true;
            }
        }
        // A new entity has to reach the client once before it can be seen flying.
        int flying = tick - 3;
        if (flying >= 0 && flying < rising) {
            for (int i = flying * PER_TICK; i < Math.min(lit.length, (flying + 1) * PER_TICK); i++) {
                drones.get(i).teleport(place(i));
            }
        }
        int ready = rising + FLIGHT + 10;
        if (!playing && tick >= ready && (soundReady.getAsBoolean() || tick >= ready + PATIENCE)) {
            playing = true;
            started = System.nanoTime();
            if (film.notes().length == 0) audience().forEach(p -> p.playSound(sound, Sound.Emitter.self()));
        }
        if (playing) show();
        tick++;
    }

    /** Follows the clock, not the tick count, so a lagging server drops frames instead of drifting from the music. */
    private void show() {
        int frame = (int) ((System.nanoTime() - started) / 1_000_000L * film.fps() / 1000);
        if (frame >= film.frames().length) {
            finish();
            return;
        }
        if (frame == shown) return;
        shown = frame;
        for (int i = 0; i < lit.length; i++) {
            boolean now = film.lit(frame, i);
            if (now != lit[i]) {
                lit[i] = now;
                drones.get(i).setBlock(now ? on : off);
            }
        }
        Film.Note[] notes = film.notes();
        for (; note < notes.length && notes[note].frame() <= frame; note++) {
            var instrument = INSTRUMENTS[notes[note].instrument() % INSTRUMENTS.length];
            float pitch = (float) Math.pow(2, (notes[note].pitch() - 12) / 12.0);
            for (Player p : audience()) p.playSound(p, instrument, SoundCategory.RECORDS, 1, pitch);
        }
    }

    private Location place(int drone) {
        return corner.clone().add(right.clone().multiply(drone % film.width())).subtract(0, drone / film.width(), 0);
    }

    private Collection<Player> audience() {
        return from.getNearbyPlayers(RANGE);
    }

    @Override
    public void finish() {
        cancel();
        from.getWorld().getPlayers().forEach(p -> p.stopSound(sound));
        drones.forEach(BlockDisplay::remove);
        drones.clear();
        ended.run();
    }
}
