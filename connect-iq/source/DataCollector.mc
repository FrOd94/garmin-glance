import Toybox.ActivityMonitor;
import Toybox.Lang;
import Toybox.SensorHistory;
import Toybox.System;
import Toybox.Time;

(:background)
module DataCollector {

    function collectPayload() as Dictionary {
        var devSettings = System.getDeviceSettings();
        var modelId = (devSettings != null && devSettings has :partNumber && devSettings.partNumber != null)
            ? devSettings.partNumber
            : "garmin";

        var payload = {
            "v" => 1,
            "ts" => Time.now().value(),
            "model" => modelId
        } as Dictionary;

        // 1. Watch battery & charging state
        var stats = System.getSystemStats();
        if (stats != null) {
            if (stats has :battery && stats.battery != null) {
                payload["batt"] = stats.battery.toNumber();
            }
            if (stats has :charging && stats.charging != null) {
                payload["chg"] = stats.charging;
            }
        }

        // 2. ActivityMonitor daily signals (recovery time, move bar, floors, active min, respiration, steps, dist, kcal)
        if (Toybox has :ActivityMonitor && ActivityMonitor has :getInfo) {
            var info = ActivityMonitor.getInfo();
            if (info != null) {
                if (info has :timeToRecovery && info.timeToRecovery != null) {
                    payload["recHrs"] = info.timeToRecovery.toNumber();
                }
                if (info has :moveBarLevel && info.moveBarLevel != null) {
                    payload["move"] = info.moveBarLevel.toNumber();
                }
                if (info has :floorsClimbed && info.floorsClimbed != null) {
                    payload["floors"] = info.floorsClimbed.toNumber();
                }
                if (info has :floorsClimbedGoal && info.floorsClimbedGoal != null) {
                    payload["floorsGoal"] = info.floorsClimbedGoal.toNumber();
                }
                if (info has :activeMinutesDay && info.activeMinutesDay != null) {
                    var amDay = info.activeMinutesDay;
                    if (amDay has :total && amDay.total != null) {
                        payload["actMin"] = amDay.total.toNumber();
                    }
                }
                if (info has :activeMinutesWeek && info.activeMinutesWeek != null) {
                    var amWk = info.activeMinutesWeek;
                    if (amWk has :total && amWk.total != null) {
                        payload["actMinWk"] = amWk.total.toNumber();
                    }
                }
                if (info has :respirationRate && info.respirationRate != null) {
                    payload["resp"] = info.respirationRate.toFloat();
                }
                if (info has :steps && info.steps != null) {
                    payload["steps"] = info.steps.toNumber();
                }
                if (info has :distance && info.distance != null) {
                    // Garmin ActivityMonitor.Info.distance is in centimeters
                    payload["distM"] = (info.distance.toFloat() / 100.0);
                }
                if (info has :calories && info.calories != null) {
                    payload["kcal"] = info.calories.toNumber();
                }
            }
        }

        // 3. SensorHistory curves (compact downsampled series to stay well within BLE mailbox limit)
        if (Toybox has :SensorHistory) {
            if (SensorHistory has :getBodyBatteryHistory) {
                var bbIter = SensorHistory.getBodyBatteryHistory({ :period => 24, :order => SensorHistory.ORDER_NEWEST_FIRST });
                var bbHist = sampleIterator(bbIter, 20);
                if (bbHist.size() > 0) {
                    var newestBb = bbHist[bbHist.size() - 1] as Array;
                    payload["bb"] = newestBb[1];
                    payload["bbHist"] = bbHist;
                }
            }

            if (SensorHistory has :getStressHistory) {
                var stIter = SensorHistory.getStressHistory({ :period => 24, :order => SensorHistory.ORDER_NEWEST_FIRST });
                var stHist = sampleIterator(stIter, 20);
                if (stHist.size() > 0) {
                    var newestSt = stHist[stHist.size() - 1] as Array;
                    payload["stress"] = newestSt[1];
                    payload["stressHist"] = stHist;
                }
            }

            if (SensorHistory has :getHeartRateHistory) {
                var hrIter = SensorHistory.getHeartRateHistory({ :period => 12, :order => SensorHistory.ORDER_NEWEST_FIRST });
                var hrHist = sampleIterator(hrIter, 12);
                if (hrHist.size() > 0) {
                    var newestHr = hrHist[hrHist.size() - 1] as Array;
                    payload["hr"] = newestHr[1];
                    payload["hrHist"] = hrHist;
                }
            }

            if (SensorHistory has :getOxygenSaturationHistory) {
                var spo2Iter = SensorHistory.getOxygenSaturationHistory({ :period => 6, :order => SensorHistory.ORDER_NEWEST_FIRST });
                var spo2Hist = sampleIterator(spo2Iter, 6);
                if (spo2Hist.size() > 0) {
                    var newestSpo2 = spo2Hist[spo2Hist.size() - 1] as Array;
                    payload["spo2"] = newestSpo2[1];
                }
            }
        }

        return payload;
    }

    function sampleIterator(iter as SensorHistory.SensorHistoryIterator?, maxCount as Number) as Array {
        var collected = [] as Array;
        if (iter == null) {
            return collected;
        }
        var sample = iter.next();
        while (sample != null && collected.size() < maxCount) {
            if (sample.when != null && sample.data != null) {
                collected.add([sample.when.value(), sample.data.toNumber()]);
            }
            sample = iter.next();
        }
        // Reverse so oldest is first and newest is last
        var ordered = [] as Array;
        for (var i = collected.size() - 1; i >= 0; i--) {
            ordered.add(collected[i]);
        }
        return ordered;
    }
}
