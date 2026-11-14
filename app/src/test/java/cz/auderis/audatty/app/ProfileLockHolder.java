package cz.auderis.audatty.app;

import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

public final class ProfileLockHolder {
    public static void main(String[] args) throws Exception {
        var profile = ApplicationPaths.audattyHome();
        Files.createDirectories(profile);
        try (var channel = FileChannel.open(profile.resolve("profile.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            if (!lock.isValid()) throw new IllegalStateException("Lock unavailable");
            System.out.println("READY");
            System.out.flush();
            System.in.read();
        }
    }
}
