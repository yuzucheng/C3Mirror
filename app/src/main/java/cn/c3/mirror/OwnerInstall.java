package cn.c3.mirror;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.Identity;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.KeyPair;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.UserInfo;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

/** One in-memory SSH identity, one owner-selected device, one fixed installer. */
final class OwnerInstall implements AutoCloseable {
    interface Confirm { boolean accept(String fingerprint); }
    private final JSch ssh = new JSch();
    private final KeyPair key;
    private volatile Session session;
    private volatile boolean closed;

    OwnerInstall() throws Exception {
        key = KeyPair.genKeyPair(ssh, KeyPair.ECDSA, 256);
        ssh.addIdentity(new Identity() {
            public boolean isEncrypted() { return false; }
            public String getName() { return "C3Mirror-setup"; }
            public String getAlgName() { return key.getKeyTypeString(); }
            public byte[] getPublicKeyBlob() { return key.getPublicKeyBlob(); }
            public byte[] getSignature(byte[] data) { return key.getSignature(data); }
            public boolean setPassphrase(byte[] ignored) { return false; }
            public void clear() { key.dispose(); }
        }, null);
    }

    String publicKey() {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        key.writePublicKey(text, "C3Mirror-setup");
        return new String(text.toByteArray(), StandardCharsets.US_ASCII).trim();
    }

    static byte[] readPackage(InputStream in) throws IOException {
        try (InputStream src = in; ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
            byte[] block = new byte[4096];
            int n;
            while ((n = src.read(block)) != -1) {
                if (buf.size() + n > 512 * 1024) throw new IOException("installer too large");
                buf.write(block, 0, n);
            }
            return buf.toByteArray();
        }
    }

    static String command(byte[] pkg) throws Exception {
        StringBuilder digest = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(pkg)) digest.append(String.format("%02x", b));
        // No user-provided command or path. Never execute a partial transfer.
        return "python3 -c 'import sys,tempfile,hashlib,pathlib,subprocess\n" +
            "b=sys.stdin.buffer.read(" + (pkg.length + 1) + ")\n" +
            "if hashlib.sha256(b).hexdigest()!=\"" + digest + "\": sys.exit(2)\n" +
            "with tempfile.TemporaryDirectory() as d:\n" +
            " p=pathlib.Path(d)/\"mirror.pyz\"\n p.write_bytes(b)\n" +
            " sys.exit(subprocess.call([sys.executable,str(p),\"install-start\"]))'";
    }

    String run(String ip, byte[] pkg, Confirm confirm) throws Exception {
        Session s = ssh.getSession("comma", ip, 22);
        session = s;
        if (closed) throw new IOException("cancelled");
        s.setConfig("PreferredAuthentications", "publickey");
        s.setConfig("StrictHostKeyChecking", "ask");
        s.setConfig("FingerprintHash", "sha256");
        s.setConfig("MaxAuthTries", "1");
        s.setUserInfo(new UserInfo() {
            public String getPassword() { return null; }
            public String getPassphrase() { return null; }
            public boolean promptPassword(String ignored) { return false; }
            public boolean promptPassphrase(String ignored) { return false; }
            public boolean promptYesNo(String text) { return !closed && confirm.accept(text); }
            public void showMessage(String text) {}
        });
        try {
            s.connect(12000);
            s.setTimeout(110000);
            ChannelExec channel = (ChannelExec) s.openChannel("exec");
            channel.setCommand(command(pkg));
            channel.setInputStream(new ByteArrayInputStream(pkg));
            ByteArrayOutputStream log = new ByteArrayOutputStream();
            OutputStream limited = new OutputStream() {
                public void write(int b) { if (log.size() < 16384) log.write(b); }
            };
            channel.setOutputStream(limited);
            channel.setErrStream(limited);
            channel.connect(10000);
            long end = System.nanoTime()+TimeUnit.SECONDS.toNanos(105);
            while (!channel.isClosed()) {
                if (closed || System.nanoTime()>end) throw new IOException("timeout");
                Thread.sleep(150);
            }
            String output = log.toString("UTF-8");
            if (channel.getExitStatus()==0 && output.contains("C3M_STARTED")) return "started";
            if (output.contains("C3M_INSTALLED")) return "reboot";
            if (output.contains("Park and power") || output.contains("IsOffroad")) return "park";
            if (output.contains("Already bundled")) return "bundled";
            if (output.contains("Existing C3 Mirror")) return "exists";
            if (output.contains("Unexpected launcher")) return "launcher";
            if (output.contains("Direct screen capture unavailable")) return "capture";
            if (output.contains("Requires AGNOS") || output.contains("Unsupported model")) return "model";
            return "unsupported";
        } finally {
            s.disconnect();
        }
    }

    public void close() {
        closed = true;
        Session s = session;
        if (s != null) s.disconnect();
        key.dispose();
    }
}
