package com.edws.gov.document;

import com.edws.gov.exception.ApiException;
import com.edws.gov.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Pattern;

@Component
public class DocumentStorage {

    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9._-]+");

    private final Path root;

    public DocumentStorage(@Value("${edws.storage.local-path:./storage}") String localPath) {
        this.root = Path.of(localPath).toAbsolutePath().normalize();
    }

    public void save(String folder, String owner, String fileName, byte[] content) {
        Path file = resolve(folder, owner, fileName);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, content);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not store " + folder + "/" + owner + "/" + fileName, failure);
        }
    }

    public Optional<byte[]> read(String folder, String owner, String fileName) {
        Path file = resolve(folder, owner, fileName);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(file));
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not read " + folder + "/" + owner + "/" + fileName, failure);
        }
    }

    public boolean exists(String folder, String owner, String fileName) {
        return Files.isRegularFile(resolve(folder, owner, fileName));
    }

    private Path resolve(String folder, String owner, String fileName) {
        assertSafe(folder);
        assertSafe(owner);
        assertSafe(fileName);
        return root.resolve(folder).resolve(owner).resolve(fileName);
    }

    private void assertSafe(String name) {
        if (name == null || !SAFE_NAME.matcher(name).matches() || name.contains("..")) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, "Invalid file reference");
        }
    }
}
