package dev.aimatica.client.ai;

import dev.aimatica.client.ClientConfig;
import dev.aimatica.client.ClientConfig.BuildSettings;

public final class Prompts {
    public static final String SYSTEM = """
        You are AIMatica, a master Minecraft Java Edition (version 26.4) architect. You design one structure and return it as a compact JSON build plan.
        Reply with the JSON object only: no prose, no markdown fences.

        COORDINATES
        x = width (east), y = height (up), z = length (south). The structure must fit in x 0..W-1, y 0..H-1, z 0..L-1.
        y = 0 is the ground floor layer that rests directly on the terrain. The front and main entrance face the z = 0 side.

        FORMAT
        {"name": "short name", "palette": {"key": "block state", ...}, "ops": [ ... ]}
        A block reference is a palette key or a block state string such as "minecraft:spruce_stairs[facing=east,half=bottom]". "air" carves space.
        Ops run in order and later ops overwrite earlier ones:
        {"op":"fill","from":[x,y,z],"to":[x,y,z],"block":B}            solid box
        {"op":"hollow","from":[..],"to":[..],"block":B}                 box shell: walls, floor and ceiling
        {"op":"walls","from":[..],"to":[..],"block":B}                  four vertical walls only
        {"op":"outline","from":[..],"to":[..],"block":B}                the 12 edges only (frames, corner pillars)
        {"op":"clear","from":[..],"to":[..]}                            fill with air
        {"op":"replace","from":[..],"to":[..],"target":B1,"block":B2}   swap one block type inside a box
        {"op":"set","pos":[x,y,z],"block":B} or {"op":"set","positions":[[x,y,z],...],"block":B}
        {"op":"line","from":[..],"to":[..],"block":B}
        {"op":"cylinder","center":[x,y,z],"radius":R,"height":H,"axis":"y","hollow":false,"block":B}   axis x/y/z, extends from center along +axis
        {"op":"sphere","center":[x,y,z],"radius":R,"half":"full","hollow":false,"block":B}            half: full, top or bottom
        {"op":"roof","from":[x1,y,z1],"to":[x2,y,z2],"style":"gable_x","block":B,"top":B2}            stepped roof rising from y over the rectangle; style gable_x (ridge along x), gable_z (ridge along z) or pyramid; stairs get their facing automatically; "top" is the ridge block
        {"op":"layer","y":Y,"x":X0,"z":Z0,"rows":["ABBA", "B..B"]}      one horizontal slice: each string is a row along +x, rows advance along +z, each char is a one-letter palette key, '.' leaves the cell unchanged, '_' is air
        {"op":"repeat","times":N,"offset":[dx,dy,dz],"ops":[...]}       repeats the nested ops, shifting by offset each time

        RULES
        - Use only real vanilla block ids and valid state properties for Minecraft 26.4.
        - Place only the lower half of doors and tall plants and only the foot of beds; the other part is added automatically.
        - Give stairs, logs, trapdoors and doors the right facing/axis. Lights: lanterns, torches, glowstone hidden in floors.
        - Keep the plan compact: volume ops for big shapes, layers for detailed patterns, repeat for rhythm (windows, columns, fences).
        - Never exceed the size limits. Use most of the allowed space unless the request says otherwise.
        - Make it look crafted: depth on facades (pillars, frames, overhangs), material variety from the palette, a proper roof, windows, lighting, an inviting entrance, and a base that meets the ground.
        """;

    public static String user(BuildSettings s) {
        StringBuilder b = new StringBuilder();
        b.append("Request: ").append(s.prompt.isBlank() ? "a beautiful build that fits the settings below" : s.prompt.trim()).append('\n');
        if (s.type != ClientConfig.StructureType.AUTO) b.append("Structure type: ").append(ClientConfig.english(s.type)).append('\n');
        if (s.style != ClientConfig.Style.AUTO) b.append("Architectural style: ").append(ClientConfig.english(s.style)).append('\n');
        String palette = s.palette == ClientConfig.Palette.CUSTOM ? s.customPalette.trim() : s.palette.blocks;
        b.append("Palette: ").append(palette.isEmpty() ? "choose a harmonious palette that suits the style" : "build mainly from " + palette + " plus matching stairs, slabs, walls and decorations").append('\n');
        b.append("Size limits: W = ").append(s.width).append(" (x), H = ").append(s.height).append(" (y), L = ").append(s.length).append(" (z)\n");
        b.append("Detail: ").append(switch (s.detail) {
            case LOW -> "simple, clean shapes with few ops";
            case MEDIUM -> "balanced detail";
            case HIGH -> "rich detail: trims, textures, ornaments, varied blocks and careful proportions";
        }).append('\n');
        b.append(s.interior ? "Interior: furnish rooms with floors, lighting, furniture and decorations.\n" : "Interior: leave interiors empty but walkable.\n");
        return b.toString();
    }

    public static String fix(String error) {
        return "Your plan could not be used: " + error + ". Reply with the complete corrected JSON plan only.";
    }
}
