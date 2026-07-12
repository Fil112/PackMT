package mt.pack.gui;

import mt.pack.util.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class SettingsMenu implements Listener {

    private static final String MENU_TITLE = ChatColor.DARK_GRAY + "PackMT: Настройки";

    /**
     * Открывает GUI меню для игрока.
     */
    public static void open(Player player) {
        // Создаем инвентарь на 3 строки (27 слотов)
        Inventory inv = Bukkit.createInventory(null, 27, MENU_TITLE);

        // Расставляем кнопки-переключатели
        inv.setItem(10, createToggleItem("Авто-бэкап", ConfigManager.isAutoBackupEnabled(),
                "Сохраняет старый архив в backups/", "перед новой сборкой."));

        inv.setItem(12, createToggleItem("Сборка при старте", ConfigManager.isAutoBuildOnStart(),
                "Автоматически собирает пак", "при запуске сервера."));

        inv.setItem(14, createToggleItem("Обновлять server.properties", ConfigManager.isAutoUpdateProperties(),
                "Записывает ссылку и хэш", "в корневой конфиг сервера."));

        inv.setItem(16, createToggleItem("Safe I/O Режим", ConfigManager.isSafeIoMode(),
                "Микро-паузы при сборке.", "Защищает от фризов диска."));

        // Кнопка закрытия
        inv.setItem(26, createItem(Material.BARRIER, ChatColor.RED + "Закрыть меню"));

        player.openInventory(inv);
    }

    /**
     * Обработка кликов внутри меню.
     */
    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(MENU_TITLE)) {
            return; // Игнорируем чужие инвентари
        }

        event.setCancelled(true); // Запрещаем забирать предметы из меню

        if (event.getCurrentItem() == null || event.getCurrentItem().getType() == Material.AIR) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();

        // Обрабатываем клики по слотам
        switch (slot) {
            case 10:
                ConfigManager.setAutoBackup(!ConfigManager.isAutoBackupEnabled());
                break;
            case 12:
                ConfigManager.setAutoBuildOnStart(!ConfigManager.isAutoBuildOnStart());
                break;
            case 14:
                ConfigManager.setAutoUpdateProperties(!ConfigManager.isAutoUpdateProperties());
                break;
            case 16:
                ConfigManager.setSafeIoMode(!ConfigManager.isSafeIoMode());
                break;
            case 26:
                player.closeInventory();
                return;
            default:
                return; // Если кликнули по пустому месту
        }

        // Воспроизводим звук и перерисовываем меню, чтобы кнопка изменила цвет
        player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
        open(player);
    }

    /**
     * Утилита для создания кнопки Вкл/Выкл.
     */
    private static ItemStack createToggleItem(String name, boolean isEnabled, String... loreLines) {
        Material material = isEnabled ? Material.LIME_DYE : Material.GRAY_DYE;
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(ChatColor.GOLD + name);
            List<String> lore = new ArrayList<>();
            for (String line : loreLines) {
                lore.add(ChatColor.GRAY + line);
            }
            lore.add("");
            if (isEnabled) {
                lore.add(ChatColor.GREEN + "▶ Включено (Нажмите, чтобы выключить)");
            } else {
                lore.add(ChatColor.RED + "▶ Выключено (Нажмите, чтобы включить)");
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * Обычная утилита для создания предмета (для кнопки Закрыть).
     */
    private static ItemStack createItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }
}