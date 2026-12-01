package cz.auderis.audatty.ssh;

import java.util.List;
import java.util.Map;

/** Provides a reviewed plan to the Swing acceptance fixture. */
public final class SftpReviewedOperationFixture {
    private SftpReviewedOperationFixture() {}

    public static SftpFileOperation.Plan newDirectory(SftpFileOperation.Request request) {
        var target = request.directory().path();
        String path = (target.endsWith("/") ? target : target + "/") + request.argument();
        var item = new SftpFileOperation.Item(null, path, SftpFileEntry.Kind.DIRECTORY);
        return new SftpFileOperation.Plan(SftpReviewedOperationFixture.class, request.kind(),
                (SftpEndpoint.Remote) request.directory().endpoint(), List.of(item), Map.of(), Map.of());
    }
}
