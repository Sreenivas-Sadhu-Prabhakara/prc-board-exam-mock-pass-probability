package openmsme.prc.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import openmsme.prc.domain.Register;

class StoreTest {

    @TempDir
    Path dir;

    private Store<Register> open() throws IOException {
        return Store.open(dir.resolve("data.json"), Codec::register, Codec::register, new Register());
    }

    @Test
    void nothingIsWrittenUntilTheFirstChange() throws IOException {
        Store<Register> s = open();
        assertFalse(Files.exists(dir.resolve("data.json")));
        s.update(r -> r.addCandidate("A Name", "test", ""));
        assertTrue(Files.exists(dir.resolve("data.json")));
    }

    @Test
    void aSavedRegisterComesBackAsItWent() throws IOException {
        Store<Register> s = open();
        s.update(r -> r.addCandidate("A Name", "test", "note"));
        Store<Register> again = open();
        assertEquals("A Name", again.read(r -> r.candidate("C1").name()));
        assertEquals(2, again.read(Register::nextCandidate).intValue(), "ids are never reused");
    }

    @Test
    void aRefusedChangeIsRolledBack() throws IOException {
        Store<Register> s = open();
        s.update(r -> r.addCandidate("A Name", "test", ""));
        assertThrows(IllegalArgumentException.class, () -> s.update(r -> {
            r.addCandidate("Second", "test", "");
            r.addCandidate("", "test", "");   // refused: no name
        }));
        assertEquals(1, s.read(r -> r.candidates().size()).intValue(), "the half-applied change was undone");
        assertEquals(1, open().read(r -> r.candidates().size()).intValue(), "and the file agrees");
    }

    @Test
    void anUnreadableFileIsAnErrorNotAnEmptyRegister() throws IOException {
        Files.writeString(dir.resolve("data.json"), "{ not json", StandardCharsets.UTF_8);
        IOException e = assertThrows(IOException.class, this::open);
        assertTrue(e.getMessage().contains("could not be read"), e.getMessage());
    }

    @Test
    void theDataFileIsReadableOnlyByItsOwner() throws IOException {
        Store<Register> s = open();
        s.update(r -> r.addCandidate("A Name", "test", ""));
        var perms = Files.getPosixFilePermissions(dir.resolve("data.json"));
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(perms));
    }
}
