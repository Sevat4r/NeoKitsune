package com.sevatar.neokitsune.pack;

/**
 * One loaded character pack (a folder under config/neokitsune/packs/).
 * arms and scale are parsed now but not used until the renderer/skin stage.
 */
public record KitsunePack(String id, String name, String prompt, Arms arms, float scale) {

    public enum Arms {
        WIDE,
        SLIM
    }
}
