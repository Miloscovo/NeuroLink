package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Registers all custom NeuroLink sound events backed by vanilla event delegation in {@code sounds.json}.
 * {@link #ALL_SOUND_PATHS} and path constants stay decoupled from {@link SoundEvent} class initialization
 * so pure unit tests can inspect them without bootstrapping Minecraft registries.
 */
public final class ModSounds {
    @FunctionalInterface
    public interface Registrar {
        Supplier<SoundEvent> register(String path, Supplier<SoundEvent> factory);
    }

    private static final String PATH_PROJECTION_CONNECT = "projection.connect";
    private static final String PATH_PROJECTION_DISCONNECT = "projection.disconnect";
    private static final String PATH_PROJECTION_BACKLASH = "projection.backlash";
    private static final String PATH_PROJECTION_TRANSITION_ENTER = "projection.transition_enter";
    private static final String PATH_PROJECTION_TRANSITION_EXIT = "projection.transition_exit";
    private static final String PATH_PROJECTION_TRANSITION_BACKLASH = "projection.transition_backlash";
    private static final String PATH_PROJECTION_BODY_ALERT = "projection.body_alert";

    private static final String PATH_TELEKINESIS_PULL = "telekinesis.pull";
    private static final String PATH_TELEKINESIS_PULL_TARGET = "telekinesis.pull_target";
    private static final String PATH_TELEKINESIS_TOOL_DEPLOY = "telekinesis.tool_deploy";
    private static final String PATH_TELEKINESIS_TOOL_RETARGET = "telekinesis.tool_retarget";
    private static final String PATH_TELEKINESIS_TOOL_RECALL = "telekinesis.tool_recall";
    private static final String PATH_TELEKINESIS_OVERLOAD_FUSE = "telekinesis.overload_fuse";

    private static final String PATH_REMOTE_INTERACT_BIND = "remote_interact.bind";
    private static final String PATH_REMOTE_INTERACT_UNBIND = "remote_interact.unbind";
    private static final String PATH_REMOTE_INTERACT_RENAME = "remote_interact.rename";
    private static final String PATH_REMOTE_INTERACT_TRIGGER = "remote_interact.trigger";
    private static final String PATH_REMOTE_INTERACT_TARGET_PULSE = "remote_interact.target_pulse";

    private static final String PATH_PROJECTILE_LOCK_CYCLE = "projectile.lock_cycle";
    private static final String PATH_PROJECTILE_LAUNCH_LOCK = "projectile.launch_lock";
    private static final String PATH_DANGER_WARNING = "danger.warning";
    private static final String PATH_DANGER_SCAN_PULSE = "danger.scan_pulse";
    private static final String PATH_VITAL_SCAN_COMPLETE = "vital_scan.complete";
    private static final String PATH_INTERFACE_EQUIP = "interface.equip";
    private static final String PATH_CHARGER_FULL = "charger.full";

    private static final String PATH_STEALTH_START = "stealth.start";
    private static final String PATH_STEALTH_PLAYBACK = "stealth.playback";
    private static final String PATH_STEALTH_BACKLASH = "stealth.backlash";

    public static final List<String> ALL_SOUND_PATHS = List.of(
            PATH_PROJECTION_CONNECT,
            PATH_PROJECTION_DISCONNECT,
            PATH_PROJECTION_BACKLASH,
            PATH_PROJECTION_TRANSITION_ENTER,
            PATH_PROJECTION_TRANSITION_EXIT,
            PATH_PROJECTION_TRANSITION_BACKLASH,
            PATH_PROJECTION_BODY_ALERT,
            PATH_TELEKINESIS_PULL,
            PATH_TELEKINESIS_PULL_TARGET,
            PATH_TELEKINESIS_TOOL_DEPLOY,
            PATH_TELEKINESIS_TOOL_RETARGET,
            PATH_TELEKINESIS_TOOL_RECALL,
            PATH_TELEKINESIS_OVERLOAD_FUSE,
            PATH_REMOTE_INTERACT_BIND,
            PATH_REMOTE_INTERACT_UNBIND,
            PATH_REMOTE_INTERACT_RENAME,
            PATH_REMOTE_INTERACT_TRIGGER,
            PATH_REMOTE_INTERACT_TARGET_PULSE,
            PATH_PROJECTILE_LOCK_CYCLE,
            PATH_PROJECTILE_LAUNCH_LOCK,
            PATH_DANGER_WARNING,
            PATH_DANGER_SCAN_PULSE,
            PATH_VITAL_SCAN_COMPLETE,
            PATH_INTERFACE_EQUIP,
            PATH_CHARGER_FULL,
            PATH_STEALTH_START,
            PATH_STEALTH_PLAYBACK,
            PATH_STEALTH_BACKLASH
    );

    public static Supplier<SoundEvent> PROJECTION_CONNECT;
    public static Supplier<SoundEvent> PROJECTION_DISCONNECT;
    public static Supplier<SoundEvent> PROJECTION_BACKLASH;
    public static Supplier<SoundEvent> PROJECTION_TRANSITION_ENTER;
    public static Supplier<SoundEvent> PROJECTION_TRANSITION_EXIT;
    public static Supplier<SoundEvent> PROJECTION_TRANSITION_BACKLASH;
    public static Supplier<SoundEvent> PROJECTION_BODY_ALERT;

    public static Supplier<SoundEvent> TELEKINESIS_PULL;
    public static Supplier<SoundEvent> TELEKINESIS_PULL_TARGET;
    public static Supplier<SoundEvent> TELEKINESIS_TOOL_DEPLOY;
    public static Supplier<SoundEvent> TELEKINESIS_TOOL_RETARGET;
    public static Supplier<SoundEvent> TELEKINESIS_TOOL_RECALL;
    public static Supplier<SoundEvent> TELEKINESIS_OVERLOAD_FUSE;

    public static Supplier<SoundEvent> REMOTE_INTERACT_BIND;
    public static Supplier<SoundEvent> REMOTE_INTERACT_UNBIND;
    public static Supplier<SoundEvent> REMOTE_INTERACT_RENAME;
    public static Supplier<SoundEvent> REMOTE_INTERACT_TRIGGER;
    public static Supplier<SoundEvent> REMOTE_INTERACT_TARGET_PULSE;

    public static Supplier<SoundEvent> PROJECTILE_LOCK_CYCLE;
    public static Supplier<SoundEvent> PROJECTILE_LAUNCH_LOCK;
    public static Supplier<SoundEvent> DANGER_WARNING;
    public static Supplier<SoundEvent> DANGER_SCAN_PULSE;
    public static Supplier<SoundEvent> VITAL_SCAN_COMPLETE;
    public static Supplier<SoundEvent> INTERFACE_EQUIP;
    public static Supplier<SoundEvent> CHARGER_FULL;

    public static Supplier<SoundEvent> STEALTH_START;
    public static Supplier<SoundEvent> STEALTH_PLAYBACK;
    public static Supplier<SoundEvent> STEALTH_BACKLASH;

    private static boolean registered = false;

    private ModSounds() {
    }

    private static Supplier<SoundEvent> registerEvent(Registrar registrar, String path) {
        return registrar.register(path, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(NeuroLinkMod.MOD_ID, path)));
    }

    public static void register(Registrar registrar) {
        if (registered) {
            return;
        }
        registered = true;

        PROJECTION_CONNECT = registerEvent(registrar, PATH_PROJECTION_CONNECT);
        PROJECTION_DISCONNECT = registerEvent(registrar, PATH_PROJECTION_DISCONNECT);
        PROJECTION_BACKLASH = registerEvent(registrar, PATH_PROJECTION_BACKLASH);
        PROJECTION_TRANSITION_ENTER = registerEvent(registrar, PATH_PROJECTION_TRANSITION_ENTER);
        PROJECTION_TRANSITION_EXIT = registerEvent(registrar, PATH_PROJECTION_TRANSITION_EXIT);
        PROJECTION_TRANSITION_BACKLASH = registerEvent(registrar, PATH_PROJECTION_TRANSITION_BACKLASH);
        PROJECTION_BODY_ALERT = registerEvent(registrar, PATH_PROJECTION_BODY_ALERT);

        TELEKINESIS_PULL = registerEvent(registrar, PATH_TELEKINESIS_PULL);
        TELEKINESIS_PULL_TARGET = registerEvent(registrar, PATH_TELEKINESIS_PULL_TARGET);
        TELEKINESIS_TOOL_DEPLOY = registerEvent(registrar, PATH_TELEKINESIS_TOOL_DEPLOY);
        TELEKINESIS_TOOL_RETARGET = registerEvent(registrar, PATH_TELEKINESIS_TOOL_RETARGET);
        TELEKINESIS_TOOL_RECALL = registerEvent(registrar, PATH_TELEKINESIS_TOOL_RECALL);
        TELEKINESIS_OVERLOAD_FUSE = registerEvent(registrar, PATH_TELEKINESIS_OVERLOAD_FUSE);

        REMOTE_INTERACT_BIND = registerEvent(registrar, PATH_REMOTE_INTERACT_BIND);
        REMOTE_INTERACT_UNBIND = registerEvent(registrar, PATH_REMOTE_INTERACT_UNBIND);
        REMOTE_INTERACT_RENAME = registerEvent(registrar, PATH_REMOTE_INTERACT_RENAME);
        REMOTE_INTERACT_TRIGGER = registerEvent(registrar, PATH_REMOTE_INTERACT_TRIGGER);
        REMOTE_INTERACT_TARGET_PULSE = registerEvent(registrar, PATH_REMOTE_INTERACT_TARGET_PULSE);

        PROJECTILE_LOCK_CYCLE = registerEvent(registrar, PATH_PROJECTILE_LOCK_CYCLE);
        PROJECTILE_LAUNCH_LOCK = registerEvent(registrar, PATH_PROJECTILE_LAUNCH_LOCK);
        DANGER_WARNING = registerEvent(registrar, PATH_DANGER_WARNING);
        DANGER_SCAN_PULSE = registerEvent(registrar, PATH_DANGER_SCAN_PULSE);
        VITAL_SCAN_COMPLETE = registerEvent(registrar, PATH_VITAL_SCAN_COMPLETE);
        INTERFACE_EQUIP = registerEvent(registrar, PATH_INTERFACE_EQUIP);
        CHARGER_FULL = registerEvent(registrar, PATH_CHARGER_FULL);

        STEALTH_START = registerEvent(registrar, PATH_STEALTH_START);
        STEALTH_PLAYBACK = registerEvent(registrar, PATH_STEALTH_PLAYBACK);
        STEALTH_BACKLASH = registerEvent(registrar, PATH_STEALTH_BACKLASH);
    }
}
