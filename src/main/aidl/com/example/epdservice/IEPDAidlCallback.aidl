// Philips firmware uses this exact package in the Binder callback descriptor.
package com.example.epdservice;

import android.content.Intent;

interface IEPDAidlCallback {
    void onServiceCallback(in Intent intent);
}
