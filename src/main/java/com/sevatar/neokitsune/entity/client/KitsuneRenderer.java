package com.sevatar.neokitsune.entity.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sevatar.neokitsune.entity.client.SkinManager;
import com.sevatar.neokitsune.entity.custom.Kitsune;
import com.sevatar.neokitsune.pack.KitsunePack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

public class KitsuneRenderer extends HumanoidMobRenderer<Kitsune, HumanoidModel<Kitsune>> {

    // PlayerModel (not plain HumanoidModel) so the skin's second layer
    // (sleeves, jacket, pants) is drawn as well as the hat.
    private final HumanoidModel<Kitsune> wideModel;
    private final HumanoidModel<Kitsune> slimModel;

    public KitsuneRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wideModel = this.model;
        this.slimModel = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public void render(Kitsune entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        // Pick the arm style from the entity's pack before every draw
        this.model = entity.getPack().arms() == KitsunePack.Arms.SLIM ? this.slimModel : this.wideModel;
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(Kitsune entity) {
        return SkinManager.getTexture(entity.getPack());
    }
}
