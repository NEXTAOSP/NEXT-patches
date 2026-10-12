package org.auroraos.privexec.server;

import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.TimeUnit;

import moe.shizuku.server.IRemoteProcess;

public class RemoteProcess extends IRemoteProcess.Stub {
    private static final String TAG = "AuroraPrivexec";
    private final Process mProcess;

    public RemoteProcess(String[] cmd, String[] env, String dir) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        if (env != null) {
            pb.environment().clear();
            for (String e : env) {
                int i = e.indexOf('=');
                if (i > 0) {
                    pb.environment().put(e.substring(0, i), e.substring(i + 1));
                }
            }
        }
        if (dir != null) {
            pb.directory(new File(dir));
        }
        mProcess = pb.start();
    }

    private static ParcelFileDescriptor pipeFrom(InputStream in) {
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            new TransferThread(in, new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])).start();
            return pipe[0];
        } catch (IOException e) {
            Log.e(TAG, "pipeFrom", e);
            return null;
        }
    }

    private static ParcelFileDescriptor pipeTo(OutputStream out) {
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            new TransferThread(new ParcelFileDescriptor.AutoCloseInputStream(pipe[0]), out).start();
            return pipe[1];
        } catch (IOException e) {
            Log.e(TAG, "pipeTo", e);
            return null;
        }
    }

    @Override
    public ParcelFileDescriptor getOutputStream() {
        return pipeTo(mProcess.getOutputStream());
    }

    @Override
    public ParcelFileDescriptor getInputStream() {
        return pipeFrom(mProcess.getInputStream());
    }

    @Override
    public ParcelFileDescriptor getErrorStream() {
        return pipeFrom(mProcess.getErrorStream());
    }

    @Override
    public int waitFor() {
        try {
            return mProcess.waitFor();
        } catch (InterruptedException e) {
            return -1;
        }
    }

    @Override
    public int exitValue() {
        return mProcess.exitValue();
    }

    @Override
    public void destroy() {
        mProcess.destroy();
    }

    @Override
    public boolean alive() {
        try {
            mProcess.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    @Override
    public boolean waitForTimeout(long timeout, String unit) {
        try {
            return mProcess.waitFor(timeout, TimeUnit.valueOf(unit));
        } catch (Exception e) {
            return false;
        }
    }

    private static final class TransferThread extends Thread {
        private final InputStream mIn;
        private final OutputStream mOut;

        TransferThread(InputStream in, OutputStream out) {
            super("plasma-privexec-pipe");
            mIn = in;
            mOut = out;
            setDaemon(true);
        }

        @Override
        public void run() {
            byte[] buf = new byte[8192];
            try {
                int n;
                while ((n = mIn.read(buf)) > 0) {
                    mOut.write(buf, 0, n);
                    mOut.flush();
                }
            } catch (IOException ignored) {
            } finally {
                try { mIn.close(); } catch (IOException ignored) {}
                try { mOut.close(); } catch (IOException ignored) {}
            }
        }
    }
}
