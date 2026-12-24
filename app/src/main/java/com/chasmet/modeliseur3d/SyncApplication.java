package com.chasmet.modeliseur3d;

import android.app.Application;
import android.util.Log;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;

/** Android ORT 1.32 adds a telemetry transport. Remove its initializer in the manifest and opt out. */
public final class SyncApplication extends Application {
    @Override public void onCreate(){super.onCreate();try{OrtEnvironment.getEnvironment().setTelemetry(false);}catch(OrtException|LinkageError|RuntimeException e){Log.w("SyncORT","Telemetry transport removed; runtime initialization will be checked by the selected engine",e);}}
}
