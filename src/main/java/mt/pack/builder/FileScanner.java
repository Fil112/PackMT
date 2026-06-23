package mt.pack.builder;

import org.bukkit.Bukkit;

import java.io.*;
import java.nio.file.*;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class FileScanner {

    public static File findPackRoot(File directory) {
        if (!directory.exists() || !directory.isDirectory()) {
            return null;
        }

        try (Stream<Path> paths = Files.walk(directory.toPath())) {
            Optional<Path> assetsPath = paths
                    .filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().equals("assets"))
                    .findFirst();

            if (assetsPath.isPresent()) {
                return assetsPath.get().getParent().toFile();
            }
        } catch (IOException e) {
            Bukkit.getLogger().severe("[PackMT] Ошибка при сканировании директории: " + directory.getName());
            e.printStackTrace();
        }

        return null;
    }

    public static void unzipArchive(File zipFile, File destDir) throws IOException {
        if (!destDir.exists()) {
            destDir.mkdirs();
        }

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry zipEntry = zis.getNextEntry();

            while (zipEntry != null) {
                File newFile = newFile(destDir, zipEntry);

                if (zipEntry.isDirectory()) {
                    if (!newFile.isDirectory() && !newFile.mkdirs()) {
                        throw new IOException("Не удалось создать директорию: " + newFile);
                    }
                } else {
                    File parent = newFile.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Не удалось создать директорию: " + parent);
                    }

                    try (FileOutputStream fos = new FileOutputStream(newFile)) {
                        byte[] buffer = new byte[1024];
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
                zipEntry = zis.getNextEntry();
            }
            zis.closeEntry();
        }
    }

    private static File newFile(File destinationDir, ZipEntry zipEntry) throws IOException {
        File destFile = new File(destinationDir, zipEntry.getName());
        String destDirPath = destinationDir.getCanonicalPath();
        String destFilePath = destFile.getCanonicalPath();

        if (!destFilePath.startsWith(destDirPath + File.separator)) {
            throw new IOException("Обнаружена попытка выхода за пределы директории в архиве: " + zipEntry.getName());
        }
        return destFile;
    }
}