// Philips firmware uses this exact package in the Binder service descriptor.
package com.example.epdservice;

import com.example.epdservice.IEPDAidlCallback;

// Client-side declarations for the calls used by this library. AIDL IDs are
// zero-based offsets from IBinder.FIRST_CALL_TRANSACTION. Keep them explicit.
interface IEPDAidlInterface {
    int sendImage(String path, int x, int y, int w, int h, boolean dither, int forceVcom) = 0;
    void goToSleep(int sleepSec) = 1;
    void getEPDInfo() = 2;
    void setLedOn(String name, boolean blink) = 6;
    void setLedOff(String name) = 7;
    void powerOff(int powerOffSec) = 8;
    void setOSReboot() = 10;
    void setEPDScreenRotate(int degree) = 16;
    int getEPDScreenRotate() = 17;
    int getServiceStatus() = 31;
    void setBootApp(String packageName) = 35;
    String getBootApp() = 36;
    void registerCallback(IEPDAidlCallback callback) = 44;
    void unregisterCallback() = 45;
}
