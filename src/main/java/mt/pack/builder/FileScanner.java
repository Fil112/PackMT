package mt.pack.builder;

import org.bukkit.Bukkit;

import java.io.*;
import java.nio.file.*;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class FileScanner {

    public static File findPackRoot(File directory) {
        if (!directory.exists() || !directory.isDirectory()) {
            return null;
        }

        // Сначала проверяем сам корень (самый частый и правильный случай)
        if (new File(directory, "assets").isDirectory() || new File(directory, "pack.mcmeta").isFile()) {
            return directory;
        }

        Path rootPath = directory.toPath();
        try (Stream<Path> paths = Files.walk(rootPath)) {
            Optional<Path> bestAssets = paths
                    .filter(p -> !isIgnoredPath(rootPath, p))
                    .filter(Files::isDirectory)
                    .filter(p -> p.getFileName() != null && "assets".equals(p.getFileName().toString()))
                    .min(Comparator.comparingInt(p -> rootPath.relativize(p).getNameCount()));

            if (bestAssets.isPresent()) {
                return bestAssets.get().getParent().toFile();
            }
        } catch (IOException e) {
            Bukkit.getLogger().severe("[PackMT] Ошибка при сканировании директории: " + directory.getName());
            e.printStackTrace();
            return null;
        }

        // Поддержка слоев, содержащих только pack.mcmeta без папки assets/
        try (Stream<Path> paths = Files.walk(rootPath)) {
            Optional<Path> bestMcmeta = paths
                    .filter(p -> !isIgnoredPath(rootPath, p))
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName() != null && "pack.mcmeta".equals(p.getFileName().toString()))
                    .min(Comparator.comparingInt(p -> rootPath.relativize(p).getNameCount()));

            if (bestMcmeta.isPresent()) {
                return bestMcmeta.get().getParent().toFile();
            }
        } catch (IOException e) {
            Bukkit.getLogger().severe("[PackMT] Ошибка при сканировании директории: " + directory.getName());
            e.printStackTrace();
        }

        return null;
    }

    private static boolean isIgnoredPath(Path root, Path path) {
        String rel = root.relativize(path).toString().replace("\\", "/");
        return rel.equals("__MACOSX") || rel.startsWith("__MACOSX/") || rel.contains("/__MACOSX/");
    }

    public static void unzipArchive(File zipFile, File destDir) throws IOException {
        if (!destDir.exists()) {
            destDir.mkdirs();
        }

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            ZipEntry zipEntry;
            byte[] buffer = new byte[8192];

            while ((zipEntry = zis.getNextEntry()) != null) {
                File newFile = newFile(destDir, zipEntry);

                if (zipEntry.isDirectory()) {
                    if (!newFile.isDirectory() && !newFile.mkdirs()) {
                        throw new IOException("Не удалось создать директорию: " + newFile);
                    }
                } else {
                    File parent = newFile.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Не удалось создать директорию: " + parent);
                    }

                    try (FileOutputStream fos = new FileOutputStream(newFile)) {
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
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