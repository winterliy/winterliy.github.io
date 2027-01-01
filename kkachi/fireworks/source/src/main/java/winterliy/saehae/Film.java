package winterliy.saehae;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/**
 * A black and white film, one bit per drone.
 * File: gzip of "SAE1", width, height, fps (bytes), frame count (int), frames (rows from the top, high bit first),
 * then note count (int) and notes (frame int, instrument byte, pitch byte 0-24).
 */
record Film(int width, int height, int fps, byte[][] frames, Note[] notes) {
    record Note(int frame, int instrument, int pitch) {}

    static Film read(InputStream raw) throws IOException {
        try (var in = new DataInputStream(new GZIPInputStream(raw))) {
            if (in.readInt() != 0x53414531) throw new IOException("not a saehae film");
            int width = in.readUnsignedByte(), height = in.readUnsignedByte(), fps = in.readUnsignedByte();
            int count = in.readInt();
            if (width < 1 || height < 1 || width * height > 2500 || fps < 1 || fps > 20 || count < 1 || count > 20 * 900) {
                throw new IOException("size out of range");
            }
            byte[][] frames = new byte[count][(width * height + 7) / 8];
            for (byte[] frame : frames) in.readFully(frame);
            int played = in.readInt();
            if (played < 0 || played > 20000) throw new IOException("too many notes");
            Note[] notes = new Note[played];
            for (int i = 0; i < played; i++) {
                notes[i] = new Note(in.readInt(), in.readUnsignedByte(), in.readUnsignedByte());
            }
            return new Film(width, height, fps, frames, notes);
        }
    }

    boolean lit(int frame, int drone) {
        return (frames[frame][drone >> 3] >> (7 - (drone & 7)) & 1) != 0;
    }
}
