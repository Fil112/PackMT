package mt.pack.builder;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

/**
 * Безопасная обфускация структуры ZIP-архива для защиты от простого вскрытия/выкачивания.
 * <p>
 * ВАЖНО: ванильный клиент Minecraft не умеет расшифровывать парольные ZIP (ZipCrypto/AES).
 * Этот модуль НЕ ломает чтение архива клиентом (совместим и с {@code java.util.zip.ZipFile},
 * и с {@code java.util.zip.ZipInputStream}), но портит контрольные суммы и метаданные в
 * Central Directory, из-за чего обычные архиваторы (Explorer, 7-Zip, WinRAR, Python zipfile)
 * считают архив поврежденным/невалидным при попытке распаковки.
 * <p>
 * Для реального AES-256-GCM шифрования (например, передачи в плагин-мост) используется
 * {@link mt.pack.util.BridgeCryptoUtil}.
 */
public final class ZipObfuscator {

    private static final int SIG_LOCAL_FILE = 0x04034b50;     // PK\x03\x04
    private static final int SIG_CENTRAL_DIR = 0x02014b50;    // PK\x01\x02
    private static final int SIG_END_CENTRAL = 0x06054b50;    // PK\x05\x06

    private ZipObfuscator() {
    }

    /**
     * Обфусцирует ZIP-архив на месте (безопасный режим: работает в ZipFile и ZipInputStream).
     *
     * @param zipFile           готовый архив
     * @param spoofCentralCrc   исказить CRC32 в Central Directory (ломает проверку целостности в архиваторах)
     * @param zeroLocalDates    обнулить время/дату в заголовках записей
     * @return количество обработанных записей в Central Directory
     */
    public static int obfuscate(File zipFile, boolean spoofCentralCrc, boolean zeroLocalDates) throws IOException {
        byte[] data = Files.readAllBytes(zipFile.toPath());
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);

        // Ищем конец Central Directory (EOCD) с конца файла
        int eocdOffset = findEocd(data);
        if (eocdOffset < 0) {
            return 0;
        }

        int cdOffset = buf.getInt(eocdOffset + 16);
        int cdSize = buf.getInt(eocdOffset + 12);
        if (cdOffset < 0 || cdSize <= 0 || cdOffset + cdSize > data.length) {
            return 0;
        }

        int patchedCount = 0;
        int pos = cdOffset;
        int cdEnd = cdOffset + cdSize;

        while (pos + 46 <= cdEnd) {
            int sig = buf.getInt(pos);
            if (sig != SIG_CENTRAL_DIR) {
                break;
            }

            int fileNameLen = buf.getShort(pos + 28) & 0xFFFF;
            int extraLen = buf.getShort(pos + 30) & 0xFFFF;
            int commentLen = buf.getShort(pos + 32) & 0xFFFF;
            int localOffset = buf.getInt(pos + 42);

            if (zeroLocalDates) {
                // Центральный заголовок: modTime (12), modDate (14)
                buf.putShort(pos + 12, (short) 0);
                buf.putShort(pos + 14, (short) 0);
            }

            if (spoofCentralCrc) {
                // Портим CRC32 только в Central Directory (pos + 16).
                // JDK ZipFile не проверяет CRC при чтении, а ZipInputStream использует LFH.
                // Обычные архиваторы (7-Zip/WinRAR/Explorer/Python) ругаются на ошибку CRC.
                int realCrc = buf.getInt(pos + 16);
                buf.putInt(pos + 16, realCrc ^ 0x5A3C96E1);
            }

            // Поправляем modTime/modDate в Local File Header
            if (zeroLocalDates && localOffset >= 0 && localOffset + 30 <= data.length) {
                int localSig = buf.getInt(localOffset);
                if (localSig == SIG_LOCAL_FILE) {
                    buf.putShort(localOffset + 10, (short) 0);
                    buf.putShort(localOffset + 12, (short) 0);
                }
            }

            patchedCount++;
            pos += 46 + fileNameLen + extraLen + commentLen;
        }

        Files.write(zipFile.toPath(), data);
        return patchedCount;
    }

    private static int findEocd(byte[] data) {
        int minOffset = Math.max(0, data.length - 65557);
        for (int i = data.length - 22; i >= minOffset; i--) {
            if (data[i] == (byte) (SIG_END_CENTRAL & 0xFF)
                    && data[i + 1] == (byte) ((SIG_END_CENTRAL >> 8) & 0xFF)
                    && data[i + 2] == (byte) ((SIG_END_CENTRAL >> 16) & 0xFF)
                    && data[i + 3] == (byte) ((SIG_END_CENTRAL >> 24) & 0xFF)) {
                return i;
            }
        }
        return -1;
    }
}
