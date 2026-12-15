package openmsme.prc.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class JsonTest {

    @Test
    void numbersReadAsExactDecimals() {
        Map<String, Object> m = Json.parseObject("{\"a\":74.995,\"b\":0.1}");
        assertEquals(new BigDecimal("74.995"), m.get("a"));
        assertEquals(new BigDecimal("0.1"), m.get("b"), "a rating must never become a binary float");
    }

    @Test
    void roundTripsNestedValues() {
        String s = Json.write(Map.of("k", List.of("a", new BigDecimal("1.50"), true)));
        assertEquals("{\"k\":[\"a\",1.50,true]}", s);
        assertEquals(List.of("a", new BigDecimal("1.50"), true), Json.parseObject(s).get("k"));
    }

    @Test
    void anglesAreEscapedSoAValueCannotCloseATag() {
        assertTrue(Json.write(Map.of("k", "</script>")).contains("\\u003c/script\\u003e"));
    }

    @Test
    void badInputIsRefusedWithThePosition() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":}"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{} trailing"));
        assertThrows(IllegalArgumentException.class, () -> Json.parseObject("[1,2]"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("[".repeat(80)));
    }
}
