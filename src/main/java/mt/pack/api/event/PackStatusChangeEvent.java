package mt.pack.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

public class PackStatusChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final PlayerResourcePackStatusEvent.Status status;
    private final String target;

    public PackStatusChangeEvent(Player player, PlayerResourcePackStatusEvent.Status status, String target) {
        this.player = player;
        this.status = status;
        this.target = target;
    }

    public Player getPlayer() {
        return player;
    }

    public PlayerResourcePackStatusEvent.Status getStatus() {
        return status;
    }

    public String getTarget() {
        return target;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
