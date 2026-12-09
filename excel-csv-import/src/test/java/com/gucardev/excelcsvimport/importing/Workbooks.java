package com.gucardev.excelcsvimport.importing;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

/** Real files for the tests: workbooks written with fastexcel, and hand-made zips. */
public final class Workbooks {

    private Workbooks() {
    }

    /** A workbook with one sheet per consumer, in order. */
    @SafeVarargs
    public static byte[] xlsx(Consumer<Worksheet>... sheets) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            Workbook workbook = new Workbook(out, "excel-csv-import-test", "1.0");
            for (int i = 0; i < sheets.length; i++) {
                sheets[i].accept(workbook.newWorksheet("Sheet" + (i + 1)));
            }
            workbook.finish();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** Writes {@code rows} from row 0, column 0. */
    public static byte[] xlsx(Object[]... rows) {
        return xlsx(sheet -> {
            for (int r = 0; r < rows.length; r++) {
                for (int c = 0; c < rows[r].length; c++) {
                    switch (rows[r][c]) {
                        case null -> {
                        }
                        case String text -> sheet.value(r, c, text);
                        case Number number -> sheet.value(r, c, number);
                        case Boolean bool -> sheet.value(r, c, bool);
                        case java.time.LocalDate date -> sheet.value(r, c, date);
                        default -> throw new IllegalArgumentException(rows[r][c].getClass().getName());
                    }
                }
            }
        });
    }

    /** One entry of {@code size} zero bytes: compresses about a thousand to one. */
    public static byte[] zipOfZeros(String entry, int size) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(entry));
            byte[] zeros = new byte[64 * 1024];
            for (int written = 0; written < size; written += zeros.length) {
                zip.write(zeros, 0, Math.min(zeros.length, size - written));
            }
            zip.closeEntry();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /**
     * A zip with one STORED (uncompressed) entry whose sizes come after the data, in a data descriptor - as
     * streaming writers produce. Valid: the central directory at the end has the sizes.
     */
    public static byte[] storedEntryWithDataDescriptor(String entry, byte[] content) {
        byte[] name = entry.getBytes(StandardCharsets.UTF_8);
        CRC32 crc = new CRC32();
        crc.update(content);
        ByteBuffer zip = ByteBuffer.allocate(200 + 2 * name.length + content.length).order(ByteOrder.LITTLE_ENDIAN);
        // local file header: flag bit 3 = sizes in a data descriptor, method 0 = STORED, sizes left 0
        zip.putInt(0x04034b50).putShort((short) 20).putShort((short) 0x0008).putShort((short) 0)
                .putShort((short) 0).putShort((short) 0x21).putInt(0).putInt(0).putInt(0)
                .putShort((short) name.length).putShort((short) 0).put(name).put(content);
        // data descriptor
        zip.putInt(0x08074b50).putInt((int) crc.getValue()).putInt(content.length).putInt(content.length);
        int centralStart = zip.position();
        zip.putInt(0x02014b50).putShort((short) 20).putShort((short) 20).putShort((short) 0x0008)
                .putShort((short) 0).putShort((short) 0).putShort((short) 0x21).putInt((int) crc.getValue())
                .putInt(content.length).putInt(content.length).putShort((short) name.length).putShort((short) 0)
                .putShort((short) 0).putShort((short) 0).putShort((short) 0).putInt(0).putInt(0).put(name);
        int centralSize = zip.position() - centralStart;
        zip.putInt(0x06054b50).putShort((short) 0).putShort((short) 0).putShort((short) 1).putShort((short) 1)
                .putInt(centralSize).putInt(centralStart).putShort((short) 0);
        byte[] bytes = new byte[zip.position()];
        zip.flip().get(bytes);
        return bytes;
    }

    /**
     * A real workbook whose first sheet is replaced by {@code sheetData} (the rows, as XML): for files no
     * spreadsheet program would write, but anyone can upload.
     */
    public static byte[] withSheetData(String sheetData) {
        byte[] workbook = xlsx(new Object[] {"placeholder"});
        String sheet = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\""
                + "http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>" + sheetData
                + "</sheetData></worksheet>";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // fastexcel's own output is one of the files ZipInputStream cannot read (see XlsxReadingTest)
        try (var in = org.apache.commons.compress.archivers.zip.ZipFile.builder().setSeekableByteChannel(
                new org.apache.commons.compress.utils.SeekableInMemoryByteChannel(workbook)).get();
             ZipOutputStream zip = new ZipOutputStream(out)) {
            for (var entry : java.util.Collections.list(in.getEntries())) {
                zip.putNextEntry(new ZipEntry(entry.getName()));
                zip.write(entry.getName().equals("xl/worksheets/sheet1.xml")
                        ? sheet.getBytes(StandardCharsets.UTF_8) : in.getInputStream(entry).readAllBytes());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** An inline-string cell. */
    public static String text(String ref, String value) {
        return "<c r=\"" + ref + "\" t=\"inlineStr\"><is><t>" + value + "</t></is></c>";
    }
}
