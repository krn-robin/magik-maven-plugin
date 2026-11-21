package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EngineResolverTest {

    private static final byte[] BUILDER_BYTES = "_package user\n$\n".getBytes(StandardCharsets.ISO_8859_1);

    @TempDir
    Path tmp;

    private static Path makeZip(Path zip, Map<String, byte[]> entries) throws IOException {
        try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(os)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return zip;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test
    void extractBuilderWritesEntryIntoDestDir() throws Exception {
        Path zip = makeZip(tmp.resolve("b.zip"), Map.of(
                "generic_builder.magik", BUILDER_BYTES,
                "PROVENANCE", "x".getBytes(StandardCharsets.UTF_8)));
        Path dest = tmp.resolve("out");

        Path out = EngineResolver.extractBuilder(zip, dest);

        assertEquals(dest.resolve("generic_builder.magik"), out);
        assertArrayEquals(BUILDER_BYTES, Files.readAllBytes(out));
        assertTrue(Files.notExists(dest.resolve("PROVENANCE")), "only the builder is extracted");
    }

    @Test
    void extractBuilderFailsWhenEntryMissing() throws IOException {
        Path zip = makeZip(tmp.resolve("b.zip"), Map.of("PROVENANCE", new byte[] {1}));

        IOException e = assertThrows(IOException.class, () -> EngineResolver.extractBuilder(zip, tmp.resolve("out")));
        assertTrue(e.getMessage().contains("generic_builder.magik"), e.getMessage());
    }

    @Test
    void verifyChecksumsPassesWhenHashesMatch() throws Exception {
        byte[] jar = "jar-bytes".getBytes(StandardCharsets.UTF_8);
        Path jarFile = Files.write(tmp.resolve("majestik.jar"), jar);
        Path sha = Files.writeString(tmp.resolve("ENGINE.sha256"), sha256(jar) + "  majestik.jar\n");

        EngineResolver.verifyChecksums(sha, Map.of("majestik.jar", jarFile));
    }

    @Test
    void verifyChecksumsFailsOnMismatch() throws Exception {
        Path jarFile = Files.write(tmp.resolve("majestik.jar"), "tampered".getBytes(StandardCharsets.UTF_8));
        Path sha = Files.writeString(tmp.resolve("ENGINE.sha256"),
                sha256("original".getBytes(StandardCharsets.UTF_8)) + "  majestik.jar\n");

        EngineResolutionException e = assertThrows(EngineResolutionException.class,
                () -> EngineResolver.verifyChecksums(sha, Map.of("majestik.jar", jarFile)));
        assertTrue(e.getMessage().contains("majestik.jar"), e.getMessage());
    }

    @Test
    void verifyChecksumsIgnoresUnknownNames() throws Exception {
        byte[] jar = "jar-bytes".getBytes(StandardCharsets.UTF_8);
        Path jarFile = Files.write(tmp.resolve("majestik.jar"), jar);
        Path sha = Files.writeString(tmp.resolve("ENGINE.sha256"),
                sha256(jar) + "  majestik.jar\n"
                + "0000000000000000000000000000000000000000000000000000000000000000  munit-1.jar\n"
                + "1111111111111111111111111111111111111111111111111111111111111111  keys.txt\n");

        // munit-1.jar and keys.txt are not in the map, so their wrong hashes are never checked.
        EngineResolver.verifyChecksums(sha, Map.of("majestik.jar", jarFile));
    }

    @Test
    void builderIsReusedOnlyWhenNotOlderThanZip() throws Exception {
        Path zip = makeZip(tmp.resolve("b.zip"), Map.of("generic_builder.magik", BUILDER_BYTES));
        Files.setLastModifiedTime(zip, FileTime.fromMillis(1_000_000_000L));
        Path builder = EngineResolver.extractBuilder(zip, tmp.resolve("out"));

        Files.setLastModifiedTime(builder, FileTime.fromMillis(2_000_000_000L));
        assertTrue(EngineResolver.isUpToDate(builder, zip), "newer extract is reused");

        Files.setLastModifiedTime(builder, FileTime.fromMillis(500_000_000L));
        assertFalse(EngineResolver.isUpToDate(builder, zip), "older extract is re-extracted");
        assertFalse(EngineResolver.isUpToDate(tmp.resolve("missing.magik"), zip), "missing extract is re-extracted");
    }
}
