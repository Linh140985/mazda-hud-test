package com.syu.ipc;

import com.syu.ipc.IModuleCallback;
import com.syu.ipc.ModuleObject;

interface IRemoteModule {
    void cmd(int cmdCode, in int[] ints, in float[] flts, in String[] strs);
    ModuleObject get(int getCode, in int[] ints, in float[] flts, in String[] strs);
    void register(IModuleCallback callback, int updateCode, int update);
    void unregister(IModuleCallback callback, int updateCode);
}
