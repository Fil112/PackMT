package mt.pack.api.event;

import mt.pack.api.PackMTBridgeSnapshot;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class PackBuildCompleteEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final boolean success;
    private final PackMTBridgeSnapshot snapshot;
    private final String reportText;

    public PackBuildCompleteEvent(boolean success, PackMTBridgeSnapshot snapshot, String reportText, boolean isAsync) {
        super(isAsync);
        this.success = success;
        this.snapshot = snapshot;
        this.reportText = reportText != null ? reportText : "";
    }

    public boolean isSuccess() {
        return success;
    }

    public PackMTBridgeSnapshot getSnapshot() {
        return snapshot;
    }

    public String getReportText() {
        return reportText;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
