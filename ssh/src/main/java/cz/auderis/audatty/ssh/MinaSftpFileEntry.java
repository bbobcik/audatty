package cz.auderis.audatty.ssh;

import org.apache.sshd.sftp.client.SftpClient;

final class MinaSftpFileEntry {
    private MinaSftpFileEntry() {}

    static SftpFileEntry from(String name, String path, SftpClient.Attributes attrs, String account) {
        var kind = attrs.isDirectory() ? SftpFileEntry.Kind.DIRECTORY
                : attrs.isSymbolicLink() ? SftpFileEntry.Kind.SYMLINK
                : attrs.isRegularFile() ? SftpFileEntry.Kind.REGULAR : SftpFileEntry.Kind.OTHER;
        Integer permissions = attrs.getFlags().contains(SftpClient.Attribute.Perms) ? attrs.getPermissions() & 07777 : null;
        String owner = attrs.getFlags().contains(SftpClient.Attribute.OwnerGroup) ? attrs.getOwner() : null;
        boolean hasAcl = attrs.getAcl() != null && !attrs.getAcl().isEmpty();
        var modified = attrs.getModifyTime() == null ? null : attrs.getModifyTime().toInstant();
        return new SftpFileEntry(name, path, kind,
                attrs.getFlags().contains(SftpClient.Attribute.Size) ? attrs.getSize() : -1,
                modified, permissions, !hasAcl && SftpFileEntry.modeDeniesReadForAccount(kind, permissions, owner, account));
    }
}
