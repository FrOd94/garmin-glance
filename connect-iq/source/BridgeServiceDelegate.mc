import Toybox.Background;
import Toybox.Communications;
import Toybox.Lang;
import Toybox.System;

(:background)
class BridgeServiceDelegate extends System.ServiceDelegate {

    function initialize() {
        ServiceDelegate.initialize();
    }

    function onTemporalEvent() as Void {
        var payload = DataCollector.collectPayload();
        if (Toybox has :Communications && Communications has :transmit) {
            Communications.transmit(payload, null, new BgTransmitListener());
        } else {
            Background.exit(null);
        }
    }
}

(:background)
class BgTransmitListener extends Communications.ConnectionListener {

    function initialize() {
        ConnectionListener.initialize();
    }

    function onComplete() as Void {
        Background.exit(true);
    }

    function onError() as Void {
        Background.exit(false);
    }
}
