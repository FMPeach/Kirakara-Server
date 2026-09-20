package org.kirakara.server.publication;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
class CatalogFilePublisher {

    static final List<String> FILE_NAMES = List.of(
            "artists.json",
            "songs.json",
            "categories.json",
            "rankings.json");

    private final ObjectMapper objectMapper;
    private final CatalogDocumentValidator validator;
    private final PublicationProperties properties;

    CatalogFilePublisher(
            ObjectMapper objectMapper,
            CatalogDocumentValidator validator,
            PublicationProperties properties) {
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.properties = properties;
    }

    void publish(CatalogDocuments documents) {
        validator.validate(documents);
        Map<String, byte[]> encoded = encode(documents);
        Path outputDirectory = properties.getOutputDirectory().toAbsolutePath().normalize();
        Path parent = outputDirectory.getParent();
        if (parent == null) {
            throw new CatalogPublicationException("Catalog output directory must have a parent");
        }
        Path staging = parent.resolve(".catalog-staging-" + UUID.randomUUID());
        Path backup = parent.resolve(".catalog-backup-" + UUID.randomUUID());
        try {
            Files.createDirectories(parent);
            Files.createDirectory(staging);
            writeAndReparse(staging, encoded);
            replaceFixedFiles(outputDirectory, staging, backup);
        } catch (IOException exception) {
            throw new CatalogPublicationException("Unable to replace the fixed catalog files", exception);
        } finally {
            deleteTree(staging);
            deleteTree(backup);
        }
    }

    boolean hasCompleteCatalog() {
        Path output = properties.getOutputDirectory().toAbsolutePath().normalize();
        return FILE_NAMES.stream().allMatch(name -> Files.isRegularFile(output.resolve(name)));
    }

    private Map<String, byte[]> encode(CatalogDocuments documents) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("artists.json", documents.artists());
        values.put("songs.json", documents.songs());
        values.put("categories.json", documents.categories());
        values.put("rankings.json", documents.rankings());
        Map<String, byte[]> encoded = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, Object> entry : values.entrySet()) {
                encoded.put(
                        entry.getKey(),
                        objectMapper.writerWithDefaultPrettyPrinter()
                                .writeValueAsBytes(entry.getValue()));
            }
        } catch (RuntimeException exception) {
            throw new CatalogPublicationException("Unable to encode the catalog JSON", exception);
        }
        return encoded;
    }

    private void writeAndReparse(Path staging, Map<String, byte[]> encoded) throws IOException {
        for (String fileName : FILE_NAMES) {
            Path file = staging.resolve(fileName);
            Files.write(file, encoded.get(fileName));
            JsonNode root = objectMapper.readTree(Files.readAllBytes(file));
            boolean expectedObject = fileName.equals("categories.json");
            if (root == null || (expectedObject ? !root.isObject() : !root.isArray())) {
                throw new CatalogPublicationException(
                        "Generated " + fileName + " has an invalid JSON root");
            }
        }
    }

    private void replaceFixedFiles(Path output, Path staging, Path backup) throws IOException {
        Files.createDirectories(output);
        Files.createDirectory(backup);
        List<String> previouslyExisting = new ArrayList<>();
        for (String fileName : FILE_NAMES) {
            Path current = output.resolve(fileName);
            if (Files.isRegularFile(current)) {
                Files.copy(
                        current,
                        backup.resolve(fileName),
                        StandardCopyOption.COPY_ATTRIBUTES);
                previouslyExisting.add(fileName);
            }
        }

        List<String> replaced = new ArrayList<>();
        try {
            for (String fileName : FILE_NAMES) {
                moveReplacing(staging.resolve(fileName), output.resolve(fileName));
                replaced.add(fileName);
            }
        } catch (IOException exception) {
            rollback(output, backup, previouslyExisting, replaced, exception);
            throw exception;
        }
    }

    private void rollback(
            Path output,
            Path backup,
            List<String> previouslyExisting,
            List<String> replaced,
            IOException original) {
        for (String fileName : replaced) {
            Path target = output.resolve(fileName);
            try {
                if (previouslyExisting.contains(fileName)) {
                    moveReplacing(backup.resolve(fileName), target);
                } else {
                    Files.deleteIfExists(target);
                }
            } catch (IOException rollbackFailure) {
                original.addSuppressed(rollbackFailure);
            }
        }
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteTree(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort cleanup; the publication result has already been decided.
                }
            });
        } catch (IOException ignored) {
            // Best-effort cleanup; a later run uses a unique temporary directory.
        }
    }
}
