package moe.matthew.homesnap;

import android.os.*;
import java.io.*;
import java.util.concurrent.*;

final class RecorderBridge {
    static final int READ = 2;
    private static final String TOKEN = "moe.matthew.homesnap.dev.Recorder";
    private static final ExecutorService writer = Executors.newSingleThreadExecutor();
    record Stream(InputStream input, long observed, int errors) {}

    // The helper only accepts a mode. It never opens paths supplied by the client.
    static boolean serve(Parcel data, Parcel reply, StackMonitor monitor) {
        data.enforceInterface(TOKEN);
        if (reply == null || data.dataAvail() != 4) return false;
        boolean export = data.readInt() == 1;
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createReliablePipe();
            writer.execute(() -> {
                try {
                    OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]);
                    RecorderFiles.send(RecorderFiles.STACKS, RecorderFiles.EVENTS, export, out);
                    out.close();
                } catch (Exception e) {
                    try { pipe[1].closeWithError("Recorder data unavailable"); }
                    catch (IOException ignored) {}
                }
            });
            reply.writeNoException();
            reply.writeLong(monitor.lastObservation);
            reply.writeInt(monitor.recordingErrors);
            pipe[0].writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static Stream read(IBinder helper, boolean export) throws IOException, RemoteException {
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(TOKEN);
            data.writeInt(export ? 1 : 0);
            if (!helper.transact(READ, data, reply, 0)) throw new IOException();
            reply.readException();
            long observed = reply.readLong();
            int errors = reply.readInt();
            ParcelFileDescriptor fd = ParcelFileDescriptor.CREATOR.createFromParcel(reply);
            return new Stream(new ParcelFileDescriptor.AutoCloseInputStream(fd), observed, errors);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
