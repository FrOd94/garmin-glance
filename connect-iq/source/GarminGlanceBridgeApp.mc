import Toybox.Application;
import Toybox.Background;
import Toybox.Communications;
import Toybox.Lang;
import Toybox.System;
import Toybox.Time;
import Toybox.WatchUi;

(:background)
class GarminGlanceBridgeApp extends Application.AppBase {

    var lastStatus as String = "Ready";
    var lastPayload as Dictionary? = null;
    var activeView as BridgeView? = null;

    function initialize() {
        AppBase.initialize();
    }

    function onStart(state as Dictionary?) as Void {
        scheduleBackgroundSync();
    }

    function onStop(state as Dictionary?) as Void {
    }

    function getInitialView() as [WatchUi.Views] or [WatchUi.Views, WatchUi.InputDelegates] {
        var view = new BridgeView(self);
        activeView = view;
        if (Toybox has :Communications && Communications has :registerForPhoneAppMessages) {
            Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
        }
        syncNow();
        return [view, new BridgeDelegate(self)];
    }

    function getServiceDelegate() as [System.ServiceDelegate] {
        return [new BridgeServiceDelegate()];
    }

    function onBackgroundData(data) as Void {
        if (data == true) {
            lastStatus = "BG sync OK";
        }
        WatchUi.requestUpdate();
    }

    function onPhoneMessage(msg as Communications.PhoneAppMessage) as Void {
        syncNow();
    }

    function scheduleBackgroundSync() as Void {
        if (Toybox has :Background && Background has :registerForTemporalEvent) {
            try {
                // Minimum Connect IQ background interval is 5 minutes.
                Background.registerForTemporalEvent(new Time.Duration(5 * 60));
            } catch (ex) {
                // Ignored if already registered or restricted
            }
        }
    }

    function syncNow() as Void {
        lastPayload = DataCollector.collectPayload();
        lastStatus = "Syncing...";
        WatchUi.requestUpdate();

        if (Toybox has :Communications && Communications has :transmit) {
            Communications.transmit(lastPayload, null, new FgTransmitListener(self));
        } else {
            lastStatus = "No BLE";
            WatchUi.requestUpdate();
        }
    }
}

class FgTransmitListener extends Communications.ConnectionListener {
    hidden var mApp as GarminGlanceBridgeApp;

    function initialize(app as GarminGlanceBridgeApp) {
        ConnectionListener.initialize();
        mApp = app;
    }

    function onComplete() as Void {
        mApp.lastStatus = "Synced OK";
        WatchUi.requestUpdate();
    }

    function onError() as Void {
        mApp.lastStatus = "Sync failed";
        WatchUi.requestUpdate();
    }
}
