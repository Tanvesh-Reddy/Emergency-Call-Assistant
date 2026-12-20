package app.emergency;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import android.util.AtomicFile;
import java.io.*;
import java.nio.*;

/** Imports just the opening clip from a user-selected document. All methods run off the UI thread. */
final class AudioImport {
    private static final String FILE = "custom-ring.pcm";

    static short[] read(Context context, Uri uri) throws IOException {
        if (!"content".equals(uri.getScheme())) throw new IOException("Select a local document");
        MediaExtractor input = new MediaExtractor();
        try {
            input.setDataSource(context, uri, null);
            for (int i = 0; i < input.getTrackCount(); i++) {
                MediaFormat format = input.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                input.selectTrack(i);
                AudioClip clip = new AudioClip();
                long deadline = SystemClock.elapsedRealtime() + 15000;
                if (MediaFormat.MIMETYPE_AUDIO_RAW.equals(mime)) {
                    ByteBuffer raw = ByteBuffer.allocateDirect(1024 * 1024);
                    while (!clip.full()) {
                        checkTime(deadline);
                        raw.clear();
                        int n = input.readSampleData(raw, 0);
                        if (n < 0) break;
                        raw.position(0).limit(n);
                        append(clip, raw, format);
                        if (!input.advance()) break;
                    }
                } else {
                    decode(input, clip, format, mime, deadline);
                }
                return clip.finish();
            }
            throw new IOException("No audio track");
        } finally { input.release(); }
    }

    private static void checkTime(long deadline) throws IOException {
        if (SystemClock.elapsedRealtime() > deadline) throw new IOException("Audio import timed out");
    }

    private static void append(AudioClip clip, ByteBuffer bytes, MediaFormat format) throws IOException {
        if (format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                != AudioFormat.ENCODING_PCM_16BIT) throw new IOException("Unsupported sample type");
        clip.append(bytes, format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
    }

    private static void decode(MediaExtractor input, AudioClip clip, MediaFormat format, String mime,
                               long deadline) throws IOException {
        MediaCodec decoder = MediaCodec.createDecoderByType(mime);
        try {
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            decoder.configure(format, null, null, 0);
            decoder.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean drained = false;
            while (!clip.full()) {
                checkTime(deadline);
                int slot = drained ? -1 : decoder.dequeueInputBuffer(5000);
                if (slot >= 0) {
                    int n = input.readSampleData(decoder.getInputBuffer(slot), 0);
                    if (n < 0) {
                        decoder.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        drained = true;
                    } else {
                        decoder.queueInputBuffer(slot, 0, n, input.getSampleTime(), 0);
                        input.advance();
                    }
                }
                int index = decoder.dequeueOutputBuffer(info, 5000);
                if (index < 0) continue;
                try {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer bytes = decoder.getOutputBuffer(index);
                        bytes.position(info.offset).limit(info.offset + info.size);
                        append(clip, bytes, decoder.getOutputFormat(index));
                    }
                } finally { decoder.releaseOutputBuffer(index, false); }
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        } finally { decoder.release(); }
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), FILE));
    }
    static void save(Context context, short[] samples) throws IOException {
        AtomicFile target = file(context);
        ByteBuffer data = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        data.asShortBuffer().put(samples);
        FileOutputStream out = target.startWrite();
        try {
            out.write(data.array());
            target.finishWrite(out);
        } catch (IOException e) {
            target.failWrite(out);
            throw e;
        }
    }
    static short[] load(Context context) throws IOException {
        AtomicFile target = file(context);
        long size = target.getBaseFile().length();
        if (size < Tones.RATE / 5 || size > Tones.LIMIT * 2 || size % 2 != 0)
            throw new IOException("Invalid clip size");
        short[] samples = new short[(int) size / 2];
        ByteBuffer.wrap(target.readFully()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
        return samples;
    }
    static void remove(Context context) { file(context).delete(); }
}
