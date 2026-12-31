package mt.pack.util;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

/**
 * Реальное AES-256-GCM шифрование архивов для безопасной передачи и хранения
 * (например, через плагин-мост между проектами).
 * <p>
 * Формат контейнера:
 * [MAGIC 8 байт "PKMTENC1"] [saltLen int] [salt] [ivLen int] [iv] [ciphertext+tag]
 */
public final class BridgeCryptoUtil {

    private static final byte[] MAGIC = "PKMTENC1".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT_LENGTH = 16;
    private static final int IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int ITERATIONS = 65536;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private BridgeCryptoUtil() {
    }

    public static void encryptFile(File inputFile, File outputFile, String password)
            throws IOException, GeneralSecurityException {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Пароль шифрования не может быть пустым");
        }

        byte[] salt = new byte[SALT_LENGTH];
        byte[] iv = new byte[IV_LENGTH];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(iv);

        SecretKey key = deriveKey(password, salt);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));

        byte[] plainBytes = Files.readAllBytes(inputFile.toPath());
        byte[] encrypted = cipher.doFinal(plainBytes);

        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        File tmp = new File(parent, outputFile.getName() + ".tmp");
        try (DataOutputStream dos = new DataOutputStream(new FileOutputStream(tmp))) {
            dos.write(MAGIC);
            dos.writeInt(salt.length);
            dos.write(salt);
            dos.writeInt(iv.length);
            dos.write(iv);
            dos.write(encrypted);
        }

        Files.move(tmp.toPath(), outputFile.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    public static byte[] decryptFile(File encryptedFile, String password)
            throws IOException, GeneralSecurityException {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Пароль расшифровки не может быть пустым");
        }

        try (DataInputStream dis = new DataInputStream(new FileInputStream(encryptedFile))) {
            byte[] header = new byte[MAGIC.length];
            dis.readFully(header);
            for (int i = 0; i < MAGIC.length; i++) {
                if (header[i] != MAGIC[i]) {
                    throw new IOException("Неверный формат зашифрованного контейнера PackMT");
                }
            }

            int saltLen = dis.readInt();
            if (saltLen <= 0 || saltLen > 128) {
                throw new IOException("Некорректная длина salt");
            }
            byte[] salt = new byte[saltLen];
            dis.readFully(salt);

            int ivLen = dis.readInt();
            if (ivLen <= 0 || ivLen > 64) {
                throw new IOException("Некорректная длина IV");
            }
            byte[] iv = new byte[ivLen];
            dis.readFully(iv);

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = dis.read(buffer)) != -1) {
                baos.write(buffer, 0, n);
            }

            SecretKey key = deriveKey(password, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return cipher.doFinal(baos.toByteArray());
        }
    }

    private static SecretKey deriveKey(String password, byte[] salt) throws GeneralSecurityException {
        SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS);
        byte[] keyBytes = factory.generateSecret(spec).getEncoded();
        return new SecretKeySpec(keyBytes, "AES");
    }
}
