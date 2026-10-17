package com.warfareadditions.neoforge.command;

import com.atsuishio.superbwarfare.data.vehicle.subdata.OBBInfo;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.definition.TemplateBuilder;
import com.warfareadditions.core.effect.HudColors;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.PartDamageHandler;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.RepairHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /warfareadditions parts|damage|repair|dump} (op level 2). The vehicle argument is optional: without it the
 * looked-at (or ridden) vehicle is used.
 */
public final class WACommands {
    private static final SimpleCommandExceptionType NOT_VEHICLE = new SimpleCommandExceptionType(
            Component.translatable("commands." + WAConstants.MOD_ID + ".not_vehicle"));
    private static final SimpleCommandExceptionType NO_PARTS = new SimpleCommandExceptionType(
            Component.translatable("commands." + WAConstants.MOD_ID + ".no_parts"));
    private static final SimpleCommandExceptionType UNKNOWN_PART = new SimpleCommandExceptionType(
            Component.translatable("commands." + WAConstants.MOD_ID + ".unknown_part"));

    private WACommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("warfareadditions")
                .requires(s -> s.hasPermission(2));

        root.then(Commands.literal("parts")
                .executes(ctx -> parts(ctx, looked(ctx)))
                .then(Commands.argument("vehicle", EntityArgument.entity())
                        .executes(ctx -> parts(ctx, EntityArgument.getEntity(ctx, "vehicle")))));

        root.then(Commands.literal("damage")
                .then(Commands.argument("vehicle", EntityArgument.entity())
                        .then(Commands.argument("part", StringArgumentType.word()).suggests(PART_SUGGESTIONS)
                                .then(Commands.argument("amount", FloatArgumentType.floatArg(0))
                                        .executes(ctx -> damage(ctx, EntityArgument.getEntity(ctx, "vehicle"),
                                                StringArgumentType.getString(ctx, "part"),
                                                FloatArgumentType.getFloat(ctx, "amount")))))));

        root.then(Commands.literal("repair")
                .executes(ctx -> repair(ctx, looked(ctx), null))
                .then(Commands.argument("vehicle", EntityArgument.entity())
                        .executes(ctx -> repair(ctx, EntityArgument.getEntity(ctx, "vehicle"), null))
                        .then(Commands.argument("part", StringArgumentType.word()).suggests(PART_SUGGESTIONS)
                                .executes(ctx -> repair(ctx, EntityArgument.getEntity(ctx, "vehicle"),
                                        StringArgumentType.getString(ctx, "part"))))));

        root.then(Commands.literal("dump")
                .executes(ctx -> dump(ctx, looked(ctx)))
                .then(Commands.argument("vehicle", EntityArgument.entity())
                        .executes(ctx -> dump(ctx, EntityArgument.getEntity(ctx, "vehicle")))));

        dispatcher.register(root);
    }

    private static final SuggestionProvider<CommandSourceStack> PART_SUGGESTIONS = (ctx, builder) -> {
        try {
            Entity e = EntityArgument.getEntity(ctx, "vehicle");
            if (e instanceof VehicleEntity v) {
                VehicleParts parts = PartManager.get(v);
                if (parts != null) {
                    List<String> ids = new ArrayList<>();
                    for (int i = 0; i < parts.size(); i++) ids.add(parts.part(i).id());
                    return SharedSuggestionProvider.suggest(ids, builder);
                }
            }
        } catch (CommandSyntaxException | RuntimeException ignored) {
            // No resolvable vehicle yet
        }
        return builder.buildFuture();
    };

    /** Vehicle the command source looks at (within 64 blocks) or rides. */
    private static Entity looked(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        Entity source = ctx.getSource().getEntityOrException();
        if (source.getVehicle() instanceof VehicleEntity v) return v;
        Vec3 eye = source.getEyePosition();
        Vec3 end = eye.add(source.getLookAngle().scale(64));
        AABB area = source.getBoundingBox().expandTowards(source.getLookAngle().scale(64)).inflate(2);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(source.level(), source, eye, end, area, e -> e instanceof VehicleEntity, 0f);
        if (hit == null) throw NOT_VEHICLE.create();
        return hit.getEntity();
    }

    private static VehicleEntity vehicle(Entity e) throws CommandSyntaxException {
        if (e instanceof VehicleEntity v) return v;
        throw NOT_VEHICLE.create();
    }

    private static VehicleParts partsOf(VehicleEntity v) throws CommandSyntaxException {
        VehicleParts parts = PartManager.get(v);
        if (parts == null) throw NO_PARTS.create();
        return parts;
    }

    private static int parts(CommandContext<CommandSourceStack> ctx, Entity e) throws CommandSyntaxException {
        VehicleEntity v = vehicle(e);
        VehicleParts parts = partsOf(v);
        ctx.getSource().sendSuccess(() -> Component.literal(PartManager.vehicleId(v) + " (" + parts.size() + " parts, hull "
                + String.format(Locale.ROOT, "%.1f/%.1f", v.getHealth(), v.getMaxHealth()) + ")").withStyle(ChatFormatting.GOLD), false);
        for (int i = 0; i < parts.size(); i++) {
            PartDefinition def = parts.part(i);
            PartState state = parts.state(i);
            int color = state == PartState.DESTROYED ? HudColors.DESTROYED_TEXT : HudColors.forFraction(parts.fraction(i), state);
            MutableComponent line = Component.literal(String.format(Locale.ROOT, " %s [%s] %.1f/%.1f %s%s%s",
                            def.id(), def.type().key(), parts.health(i), parts.maxHealth(i), state.key(),
                            parts.burning(i) ? " BURNING" : "", parts.enabled(i) ? "" : " (disabled by config)"))
                    .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(color & 0xFFFFFF)));
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return parts.size();
    }

    private static int damage(CommandContext<CommandSourceStack> ctx, Entity e, String partId, float amount) throws CommandSyntaxException {
        VehicleEntity v = vehicle(e);
        VehicleParts parts = partsOf(v);
        int index = parts.definition().indexOf(partId);
        if (index < 0) throw UNKNOWN_PART.create();
        PartDamageHandler.damagePart(v, parts, index, amount);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands." + WAConstants.MOD_ID + ".damaged", partId,
                String.format(Locale.ROOT, "%.1f", parts.health(index)), parts.state(index).key()), true);
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> ctx, Entity e, String partId) throws CommandSyntaxException {
        VehicleEntity v = vehicle(e);
        VehicleParts parts = partsOf(v);
        int index = -1;
        if (partId != null) {
            index = parts.definition().indexOf(partId);
            if (index < 0) throw UNKNOWN_PART.create();
        }
        RepairHandler.repairFully(v, parts, index);
        String what = partId == null ? "*" : partId;
        ctx.getSource().sendSuccess(() -> Component.translatable("commands." + WAConstants.MOD_ID + ".repaired", what), true);
        return 1;
    }

    private static int dump(CommandContext<CommandSourceStack> ctx, Entity e) throws CommandSyntaxException {
        VehicleEntity v = vehicle(e);
        String id = PartManager.vehicleId(v);
        List<TemplateBuilder.SbwBox> boxes = new ArrayList<>();
        List<OBBInfo> infos = v.getObb();
        if (infos != null) {
            for (OBBInfo info : infos) {
                Vec3 pos = info.getPosition();
                Vec3 size = info.getSize();
                String part = info.getPart() == null ? "Body" : partTag(info.getPart().name());
                boxes.add(new TemplateBuilder.SbwBox(part, info.getTransform(),
                        new double[]{pos.x, pos.y, pos.z}, new double[]{size.x, size.y, size.z}));
            }
        }
        String engine = v.getEngineInfo() == null ? "" : v.getEngineInfo().getClass().getSimpleName();
        List<String> weapons = new ArrayList<>(v.getGunDataMap().keySet());
        String json = TemplateBuilder.build(id, boxes, v.getBbWidth(), v.getBbHeight(),
                engine.contains("Track"), engine.contains("Helicopter"), weapons);

        Path file = FMLPaths.GAMEDIR.get().resolve(WAConstants.MOD_ID).resolve("dumps")
                .resolve(id.replace(':', '_') + ".json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            ctx.getSource().sendFailure(Component.literal("Could not write " + file + ": " + ex.getMessage()));
        }
        String target = "data/" + WAConstants.MOD_ID + "/" + WAConstants.DEFINITION_FOLDER + "/" + id.replace(':', '/') + ".json";
        ctx.getSource().sendSuccess(() -> Component.translatable("commands." + WAConstants.MOD_ID + ".dumped",
                        Component.literal(file.toString()).withStyle(ChatFormatting.UNDERLINE), target)
                .withStyle(Style.EMPTY
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, json))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("commands." + WAConstants.MOD_ID + ".click_to_copy")))), false);
        return 1;
    }

    /** SBW enum constant name (WHEEL_LEFT) → its JSON name (WheelLeft). */
    private static String partTag(String enumName) {
        StringBuilder sb = new StringBuilder();
        for (String piece : enumName.toLowerCase(Locale.ROOT).split("_")) {
            if (piece.isEmpty()) continue;
            sb.append(Character.toUpperCase(piece.charAt(0))).append(piece.substring(1));
        }
        return sb.toString();
    }
}
