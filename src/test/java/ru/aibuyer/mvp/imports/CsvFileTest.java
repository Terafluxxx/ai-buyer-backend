package ru.aibuyer.mvp.imports;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CsvFileTest {
    private CsvFile parse(CsvFile.Type type, String csv) {
        return CsvFile.parse(type, csv.getBytes(StandardCharsets.UTF_8));
    }

    @Test void preservesFileOrderAndLogicalRowNumbers() {
        var csv = parse(CsvFile.Type.PRODUCTS, "\uFEFFname,sku,category\r\n\r\n\"Булка, \"\"ржаная\"\"\r\nбольшая\",B,\r\nЧай,T,Напитки");
        assertEquals(List.of("name","sku","category"), csv.header());
        assertEquals(List.of(new CsvFile.Row(3, List.of("Булка, \"ржаная\"\r\nбольшая","B","")),
                new CsvFile.Row(4, List.of("Чай","T","Напитки"))), csv.rows());
    }

    @Test void acceptsAllHeaderTypesAndHeaderOnlyFile() {
        assertTrue(parse(CsvFile.Type.PRODUCTS,"sku,name").rows().isEmpty());
        assertTrue(parse(CsvFile.Type.INVENTORY,"quantity,sku\n").rows().isEmpty());
        assertTrue(parse(CsvFile.Type.SALES,"quantity,sale_date,sku").rows().isEmpty());
        assertTrue(parse(CsvFile.Type.SUPPLIERS,"supplier_name,sku,price,min_order,delivery_days").rows().isEmpty());
    }

    @Test void rejectsMalformedInputBeforeReturningRows() {
        for (String csv : List.of("", "SKU,name","sku,Name","sku,sku","sku,name,other",
                "sku,name\na,b\nc","sku,name\na,b,c","sku,name\na,\"b","sku,name\na,\"b\"x",
                "sku,name\na,b\"","sku,name\ra,b")) {
            assertEquals("INVALID_CSV",assertThrows(CsvFile.Invalid.class,()->parse(CsvFile.Type.PRODUCTS,csv)).getMessage());
        }
        assertThrows(CsvFile.Invalid.class,()->CsvFile.parse(CsvFile.Type.PRODUCTS,new byte[]{(byte)0xff}));
    }

    @Test void boundsFileSizeAndNonblankDataRows() {
        String full = "sku,name\n"+"a,b\n".repeat(10_000);
        assertEquals(10_000,parse(CsvFile.Type.PRODUCTS,full+"\n").rows().size());
        assertEquals("CSV_ROW_LIMIT",assertThrows(CsvFile.Invalid.class,()->parse(CsvFile.Type.PRODUCTS,full+"a,b")).getMessage());
        assertEquals("FILE_TOO_LARGE",assertThrows(CsvFile.Invalid.class,
                ()->CsvFile.parse(CsvFile.Type.PRODUCTS,new byte[CsvFile.MAX_BYTES+1])).getMessage());
    }
}
