package dev.chifir4ik.overscreen.compat;

import net.minecraft.resources.ResourceLocation;

/** Зарегистрированная текстура: идентификатор + фактический размер в пикселях (нужен для uv при зуме). */
public record Tex(ResourceLocation id, int w, int h) { }
