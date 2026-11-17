package cz.auderis.audatty.ssh;

import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.impl.DefaultCloseableHandle;
import org.apache.sshd.sftp.common.SftpConstants;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SftpReadHandleTest {
    @Test
    void rejectsALinkIntroducedWhileTheHandleIsOpened() {
        String path = "/config/app.conf";
        var regular = new SftpClient.Attributes().perms(0100600);
        regular.setType(SftpConstants.SSH_FILEXFER_TYPE_REGULAR);
        var link = new SftpClient.Attributes().perms(0120777);
        link.setType(SftpConstants.SSH_FILEXFER_TYPE_SYMLINK);
        var pathReads = new AtomicInteger();
        var closed = new AtomicBoolean();
        var client = (SftpClient) Proxy.newProxyInstance(SftpClient.class.getClassLoader(), new Class<?>[]{SftpClient.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getVersion" -> 3;
                    case "lstat" -> pathReads.getAndIncrement() == 0 ? regular : link;
                    case "open" -> new DefaultCloseableHandle((SftpClient) proxy, path, new byte[]{12});
                    case "stat" -> regular;
                    case "canonicalPath" -> path;
                    case "close" -> { closed.set(true); yield null; }
                    default -> throw new AssertionError("Unexpected SFTP operation " + method.getName());
                });
        assertThatThrownBy(() -> SftpReadHandle.open(client, path)).isInstanceOf(IOException.class);
        assertThat(closed).isTrue();
    }
}
