package dev.chifir4ik.overscreen.compat;

import net.minecraft.resources.Identifier;

/** Зарегистрированная текстура: идентификатор + фактический размер в пикселях (нужен для uv при зуме). */
public record Tex(Identifier id, int w, int h) { }
