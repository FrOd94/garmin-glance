import Toybox.Graphics;
import Toybox.Lang;
import Toybox.WatchUi;

class BridgeView extends WatchUi.View {
    hidden var mApp as GarminGlanceBridgeApp;

    function initialize(app as GarminGlanceBridgeApp) {
        View.initialize();
        mApp = app;
    }

    function onUpdate(dc as Graphics.Dc) as Void {
        var w = dc.getWidth();
        var h = dc.getHeight();
        var cx = w / 2;

        dc.setColor(Graphics.COLOR_BLACK, Graphics.COLOR_BLACK);
        dc.clear();

        var data = mApp.lastPayload;
        var batt = (data != null && data.hasKey("batt")) ? data["batt"].toString() + "%" : "--";
        var bb = (data != null && data.hasKey("bb")) ? data["bb"].toString() : "--";
        var st = (data != null && data.hasKey("stress")) ? data["stress"].toString() : "--";
        var rec = (data != null && data.hasKey("recHrs")) ? data["recHrs"].toString() + "h" : "--";

        // Title
        dc.setColor(0x38BDF8, Graphics.COLOR_TRANSPARENT);
        dc.drawText(cx, (h * 0.12).toNumber(), Graphics.FONT_SMALL, "GLANCE BRIDGE", Graphics.TEXT_JUSTIFY_CENTER);

        // Status pill
        var stColor = mApp.lastStatus.equals("Synced OK") ? 0x34D399 : 0xFBBF24;
        dc.setColor(stColor, Graphics.COLOR_TRANSPARENT);
        dc.drawText(cx, (h * 0.24).toNumber(), Graphics.FONT_TINY, mApp.lastStatus, Graphics.TEXT_JUSTIFY_CENTER);

        // Metrics grid
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText((w * 0.30).toNumber(), (h * 0.40).toNumber(), Graphics.FONT_MEDIUM, batt, Graphics.TEXT_JUSTIFY_CENTER);
        dc.drawText((w * 0.70).toNumber(), (h * 0.40).toNumber(), Graphics.FONT_MEDIUM, bb, Graphics.TEXT_JUSTIFY_CENTER);

        dc.setColor(0x94A0B4, Graphics.COLOR_TRANSPARENT);
        dc.drawText((w * 0.30).toNumber(), (h * 0.54).toNumber(), Graphics.FONT_XTINY, "BATTERY", Graphics.TEXT_JUSTIFY_CENTER);
        dc.drawText((w * 0.70).toNumber(), (h * 0.54).toNumber(), Graphics.FONT_XTINY, "BODY BATT", Graphics.TEXT_JUSTIFY_CENTER);

        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText((w * 0.30).toNumber(), (h * 0.65).toNumber(), Graphics.FONT_SMALL, st, Graphics.TEXT_JUSTIFY_CENTER);
        dc.drawText((w * 0.70).toNumber(), (h * 0.65).toNumber(), Graphics.FONT_SMALL, rec, Graphics.TEXT_JUSTIFY_CENTER);

        dc.setColor(0x94A0B4, Graphics.COLOR_TRANSPARENT);
        dc.drawText((w * 0.30).toNumber(), (h * 0.76).toNumber(), Graphics.FONT_XTINY, "STRESS", Graphics.TEXT_JUSTIFY_CENTER);
        dc.drawText((w * 0.70).toNumber(), (h * 0.76).toNumber(), Graphics.FONT_XTINY, "RECOVERY", Graphics.TEXT_JUSTIFY_CENTER);

        // Footer hint
        dc.setColor(0x38BDF8, Graphics.COLOR_TRANSPARENT);
        dc.drawText(cx, (h * 0.87).toNumber(), Graphics.FONT_XTINY, "Tap / START to Sync", Graphics.TEXT_JUSTIFY_CENTER);
    }
}
