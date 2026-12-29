package com.imotor.framework.policy;

// Somente assinatura para javac. A central fornece a implementação.
public abstract class InputCallback {
    public abstract boolean onInterestKey(int code);
    public abstract boolean onKeyPressed(int code);
    public abstract boolean onKeyReleased(int code);
}
