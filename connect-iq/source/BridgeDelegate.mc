import Toybox.Lang;
import Toybox.WatchUi;

class BridgeDelegate extends WatchUi.BehaviorDelegate {
    hidden var mApp as GarminGlanceBridgeApp;

    function initialize(app as GarminGlanceBridgeApp) {
        BehaviorDelegate.initialize();
        mApp = app;
    }

    function onSelect() as Boolean {
        mApp.syncNow();
        return true;
    }

    function onTap(clickEvent as WatchUi.ClickEvent) as Boolean {
        mApp.syncNow();
        return true;
    }
}
