package com.syu.ipc;

import android.os.Parcel;
import android.os.Parcelable;

public class ModuleObject implements Parcelable {
    public int[] ints;
    public float[] flts;
    public String[] strs;

    public ModuleObject() {
    }

    protected ModuleObject(Parcel in) {
        ints = in.createIntArray();
        flts = in.createFloatArray();
        strs = in.createStringArray();
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeIntArray(ints);
        dest.writeFloatArray(flts);
        dest.writeStringArray(strs);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    public static final Creator<ModuleObject> CREATOR = new Creator<ModuleObject>() {
        @Override
        public ModuleObject createFromParcel(Parcel in) {
            return new ModuleObject(in);
        }

        @Override
        public ModuleObject[] newArray(int size) {
            return new ModuleObject[size];
        }
    };
}
