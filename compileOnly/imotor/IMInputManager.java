package com.imotor.framework.policy;

public class IMInputManager {
    public static native IMInputManager getInstance();
    public native void registerInputCallback(InputCallback callback);
    public native void unRegisterInputCallback(InputCallback callback);
}
