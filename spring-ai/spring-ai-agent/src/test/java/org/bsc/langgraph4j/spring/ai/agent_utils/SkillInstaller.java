package org.bsc.langgraph4j.spring.agent_utils;

import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

import static java.util.Objects.requireNonNull;

public final class SkillInstaller {

    public static class Builder {
        private Path destinationDirectory;

        public Builder installDirectory(Path installDirectory) {
            this.destinationDirectory = installDirectory;
            return this;
        }

        public Builder installDirectory(String installDirectory) {
            this.destinationDirectory = Path.of(installDirectory);
            return this;
        }

        public SkillInstaller build() {
            requireNonNull(destinationDirectory, "installDirectory must not be null");
            return new SkillInstaller(this);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    /** POSIX mode used by the assembly descriptor for bundled executable tools. */
    private static final Set<PosixFilePermission> EXECUTABLE_PERMISSIONS = Set.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
            PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE);


    private final Path destinationDirectory;

    /** Prevents instantiation of this command-line utility. */
    private SkillInstaller(Builder builder ) {
        this.destinationDirectory = builder.destinationDirectory;
    }

    public Path install(@NonNull String resourceDirectory ) throws IOException {
        final var finalDirectory = destinationDirectory.resolve(
                resourceDirectory.replaceFirst("^/+", "") ); // Replace directory separators with underscores

        // Resolve the bundle resourceDirectory before copying its contents into the installed distribution.
        final var bundle = SkillInstaller.class.getResource(resourceDirectory);
        if (bundle == null) {
            throw new IllegalStateException("Missing bundled resource: %s".formatted(resourceDirectory));
        }
        try {
            // A private ZIP filesystem keeps concurrent installations from sharing a closeable handle.
            if (bundle.openConnection() instanceof JarURLConnection connection) {
                try (var fileSystem = FileSystems.newFileSystem(Path.of(connection.getJarFileURL().toURI()))) {
                    copyDirectory(fileSystem.getPath(resourceDirectory), finalDirectory);
                }
            } else {
                // Development builds expose resources directly as filesystem directories.
                copyDirectory(Path.of(bundle.toURI()), finalDirectory);
            }
        } catch (URISyntaxException e) {
            throw new IOException("Invalid bundled resource location: %s".formatted(bundle), e);
        }

        return finalDirectory.toAbsolutePath().normalize();
    }

    private void copyDirectory(Path source, Path destination) throws IOException {
        // Close the traversal stream promptly, including when a copy fails.
        try (var paths = Files.walk(source)) {
            for (var iterator = paths.iterator(); iterator.hasNext();) {
                final var path = iterator.next();
                // Resolve text rather than a Path because source and destination may use different providers.
                final var target = destination.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    // Copy available attributes, then restore executable bits when the source is a ZIP entry.
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                    if (isExecutableBundleResource(source.relativize(path))
                            && Files.getFileAttributeView(path, PosixFileAttributeView.class) == null) {
                        // ZIP resources have no POSIX view, so restore the mode recorded by the assembly descriptor.
                        markExecutable(target);
                    }
                }
            }
        }
    }
    private boolean isExecutableBundleResource(Path relativePath) {
        for (var parent = relativePath.getParent(); parent != null; parent = parent.getParent()) {
            var directory = parent.getFileName().toString();
            if ("bin".equals(directory) || "codex-path".equals(directory)) {
                return true; // These dependency directories contain the packaged tools that must remain runnable.
            }
        }
        return false; // Files outside the dependency executable directories retain their copied mode.
    }

    private void markExecutable(Path target) throws IOException {
        // A non-POSIX destination has no executable mode to preserve.
        if (Files.getFileAttributeView(target, PosixFileAttributeView.class) == null) {
            return;
        }

        // The archive marks these entries 0755; ZIP filesystem copies otherwise default to non-executable files.
        Files.setPosixFilePermissions(target, EXECUTABLE_PERMISSIONS);
    }
}
