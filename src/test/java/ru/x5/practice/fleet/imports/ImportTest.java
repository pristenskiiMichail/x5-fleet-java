package ru.x5.practice.fleet.imports;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ImportTest {
    @Autowired ImportService service;
    @Autowired JdbcTemplate jdbc;

    @Test
    void rejectsOnlyBadRowsAndRepeatsWithoutInserting() {
        jdbc.update("DELETE FROM fuel_norms WHERE fuel_type = 'diesel'");
        String csv = """
                season,coefficient,fuel_type
                winter,3.50,diesel
                winter,1.10,diesel
                winter,1.10,diesel
                summer,1.00,diesel,extra
                summer,1.00,diesel
                """;

        var first = service.load(Dataset.FUEL_NORMS, csv);
        assertEquals(5, first.total());
        assertEquals(2, first.accepted());
        assertEquals(1, first.skipped());
        assertEquals(2, first.rejected());
        assertEquals(2, first.errors().getFirst().row());
        assertEquals("INVALID_VALUE", first.errors().getFirst().code());
        assertEquals("PARSE_ERROR", first.errors().getLast().code());

        var again = service.load(Dataset.FUEL_NORMS, csv);
        assertEquals(0, again.accepted());
        assertEquals(3, again.skipped());
        assertEquals(first.errors(), again.errors());
    }

    @Test
    void handlesQuotedCommaEscapedQuoteAndMultilineField() {
        CsvReader reader = new CsvReader("id,text\r\n1,\"Склад, \"\"Юг\"\"\nМосква\"\r\n2,\r\n");
        assertEquals(1, reader.next().number());
        assertEquals(List.of("1", "Склад, \"Юг\"\nМосква"), reader.next().cells());
        CsvReader.Row last = reader.next();
        assertEquals(4, last.number());
        assertEquals(List.of("2", ""), last.cells());
        assertNull(reader.next());
    }
}
