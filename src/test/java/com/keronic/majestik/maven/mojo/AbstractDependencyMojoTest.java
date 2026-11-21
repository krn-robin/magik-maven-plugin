package com.keronic.majestik.maven.mojo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import com.keronic.majestik.maven.deps.Coordinate;

import org.junit.jupiter.api.Test;

class AbstractDependencyMojoTest {

    private static Coordinate c(String text) {
        return Coordinate.parse(text);
    }

    private static List<Coordinate> cs(String... texts) {
        return java.util.Arrays.stream(texts).map(AbstractDependencyMojoTest::c).toList();
    }

    @Test
    void identicalListsHaveNoDifference() {
        List<Coordinate> list = cs("g:a:1", "g:b:1");
        assertEquals(List.of(), AbstractDependencyMojo.differenceLines(list, list));
    }

    @Test
    void addsRemovesAndChangesAreListed() {
        List<Coordinate> wanted = cs("g:a:2", "g:new:1", "g:keep:1");
        List<Coordinate> actual = cs("g:a:1", "g:keep:1", "g:gone:1");
        assertEquals(List.of("~ g:a: 1 -> 2", "+ g:new:1", "- g:gone:1"),
                AbstractDependencyMojo.differenceLines(wanted, actual));
    }

    @Test
    void orderOnlyDifferenceIsAddAndRemove() {
        // Same set, different order: the set of coordinates matches, so no line is reported.
        assertEquals(List.of(), AbstractDependencyMojo.differenceLines(cs("g:a:1", "g:b:1"), cs("g:b:1", "g:a:1")));
    }

    @Test
    void managedVersionsAreMatchedByArtifact() {
        assertEquals(List.of("~ g:a: null -> 1"),
                AbstractDependencyMojo.differenceLines(cs("g:a:1"), cs("g:a")));
    }

    @Test
    void describeDifferenceListsBothSidesAndDifferences() {
        String text = AbstractDependencyMojo.describeDifference(cs("g:a:1", "g:b"), cs("g:c:1"));
        assertTrue(text.contains("wanted (module.def): [g:a:1, g:b]"), text);
        assertTrue(text.contains("actual (pom.xml):    [g:c:1]"), text);
        assertTrue(text.contains("+ g:a:1"), text);
        assertTrue(text.contains("+ g:b"), text);
        assertTrue(text.contains("- g:c:1"), text);
    }

    @Test
    void describeDifferenceRendersEmptyLists() {
        String text = AbstractDependencyMojo.describeDifference(List.of(), List.of());
        assertTrue(text.contains("wanted (module.def): []"), text);
        assertTrue(text.contains("actual (pom.xml):    []"), text);
    }

    @Test
    void unionIsSortedAndTolerantOfNulls() {
        Set<String> union = AbstractDependencyMojo.union(List.of("runtime", "compiler"), List.of("extra", "compiler"));
        assertEquals(List.of("compiler", "extra", "runtime"), List.copyOf(union));
        assertEquals(List.of("x"), List.copyOf(AbstractDependencyMojo.union(null, List.of("x"))));
        assertTrue(AbstractDependencyMojo.union(null, null).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> union(List.of("a"), null).add("b"));
    }

    private static Set<String> union(List<String> a, List<String> b) {
        return AbstractDependencyMojo.union(a, b);
    }
}
