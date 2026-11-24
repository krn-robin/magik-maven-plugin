package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.keronic.majestik.maven.engine.LoadList.LoadListException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LoadListTest {

    @TempDir
    Path tmp;

    private Path write(String relative, String content) throws IOException {
        Path file = tmp.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    private Path touch(String relative) throws IOException {
        return write(relative, "_package user\n");
    }

    /** The message lines after the header, i.e. one per problem. */
    private static List<String> problemLines(LoadListException e) {
        return e.getMessage().lines().skip(1).map(String::strip).toList();
    }

    @Test
    void flatListResolvesNamesInOrder() throws Exception {
        write("load_list.txt", "source/\n");
        write("source/load_list.txt", "a\nb.magik\n");
        Path a = touch("source/a.magik");
        Path b = touch("source/b.magik");

        assertEquals(List.of(a, b), LoadList.sources(tmp));
        LoadList.validate(tmp);
    }

    @Test
    void nestedDirectoryRecursesAndAcceptsSlashBar() throws Exception {
        write("load_list.txt", "source/\n");
        write("source/load_list.txt", "top\nsub/\nsub/bar\n");
        write("source/sub/load_list.txt", "deep\n");
        Path top = touch("source/top.magik");
        Path deep = touch("source/sub/deep.magik");
        Path bar = touch("source/sub/bar.magik");

        assertEquals(List.of(top, deep, bar), LoadList.sources(tmp));
    }

    @Test
    void commentsBlankLinesAndCrlfAreIgnored() throws Exception {
        write("load_list.txt", "# header comment\r\n\r\nsource/\r\n");
        write("source/load_list.txt", "   # only a comment\r\n\t\r\na   # trailing comment\r\n\r\nb\r\n");
        Path a = touch("source/a.magik");
        Path b = touch("source/b.magik");

        assertEquals(List.of(a, b), LoadList.sources(tmp));
    }

    @Test
    void multipleMissingFilesAreReportedTogetherWithLineNumbers() throws Exception {
        write("load_list.txt", "source/\n");
        write("source/load_list.txt", "a\n# nothing here\nmissing1 # trailing\n\nmissing2.magik\n");
        touch("source/a.magik");

        LoadListException e = assertThrows(LoadListException.class, () -> LoadList.sources(tmp));

        assertEquals(List.of(
                "source/load_list.txt:3: missing1 -> source/missing1.magik not found",
                "source/load_list.txt:5: missing2.magik -> source/missing2.magik not found"),
                problemLines(e));
        assertTrue(e.getMessage().startsWith("Invalid module load list:"));
    }

    @Test
    void missingNestedListIsReported() throws Exception {
        write("load_list.txt", "source/\n");
        write("source/load_list.txt", "a\nghost/\n");
        touch("source/a.magik");

        LoadListException e = assertThrows(LoadListException.class, () -> LoadList.validate(tmp));

        assertEquals(List.of("source/load_list.txt:2: ghost/ -> source/ghost/load_list.txt not found"),
                problemLines(e));
    }

    @Test
    void missingSourceListIsReportedFromRootEntry() throws Exception {
        write("load_list.txt", "source/\n");

        LoadListException e = assertThrows(LoadListException.class, () -> LoadList.validate(tmp));

        assertEquals(List.of("load_list.txt:1: source/ -> source/load_list.txt not found"), problemLines(e));
    }

    @Test
    void moduleWithoutAnyLoadListIsSourceless() throws Exception {
        touch("module.def");

        assertTrue(LoadList.isSourceless(tmp));
        assertEquals(List.of(), LoadList.sources(tmp));
        LoadList.validate(tmp);
    }

    @Test
    void moduleWithSourceListButNoRootListIsNotSourceless() throws Exception {
        write("source/load_list.txt", "a\n");
        touch("source/a.magik");

        assertFalse(LoadList.isSourceless(tmp));
        LoadListException e = assertThrows(LoadListException.class, () -> LoadList.validate(tmp));
        assertTrue(e.getMessage().contains("load_list.txt not found in " + tmp.toAbsolutePath().normalize()),
                e.getMessage());
    }

    @Test
    void moduleWithRootListIsNotSourceless() throws Exception {
        write("load_list.txt", "source/\n");
        write("source/load_list.txt", "");

        assertFalse(LoadList.isSourceless(tmp));
    }

    @Test
    void sourceListWithoutRootListGetsHint() throws Exception {
        write("source/load_list.txt", "a\n");
        touch("source/a.magik");

        LoadListException e = assertThrows(LoadListException.class, () -> LoadList.validate(tmp));

        assertTrue(e.getMessage().contains("source/load_list.txt exists, but the builder reads the list at the"
                + " module root"), e.getMessage());
    }

    @Test
    void cycleIsReportedInsteadOfRecursingForever() throws Exception {
        write("load_list.txt", "source/\n");
        write("source/load_list.txt", "loop/\n");
        write("source/loop/load_list.txt", "../\n");

        LoadListException e = assertThrows(LoadListException.class, () -> LoadList.validate(tmp));

        assertEquals(List.of("source/loop/load_list.txt:1: ../ -> source/load_list.txt is already being read (cycle)"),
                problemLines(e));
    }
}
