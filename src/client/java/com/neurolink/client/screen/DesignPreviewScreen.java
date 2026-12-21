package com.neurolink.client.screen;

import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;
import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonParser;
import net.minecraft.client.gui.tooltip.Tooltip;

/** Read-only view. Only an index and a server-issued token go back to the server. */
public final class DesignPreviewScreen extends Screen {
    private record Tile(int x,int y,int z,BlockState state) {}
    private record View(int cost,String recipe,List<Tile> tiles,int width,int height,int depth,
                        java.util.BitSet enclosed) {}

    private static java.util.BitSet enclosedTiles(List<Tile> tiles,int w,int h,int d) {
        var opaque=new java.util.BitSet(w*h*d);
        int layer=w*d;
        for (Tile tile:tiles) {
            if (tile.state.isOpaqueFullCube(net.minecraft.world.EmptyBlockView.INSTANCE,net.minecraft.util.math.BlockPos.ORIGIN))
                opaque.set(tile.x+w*tile.z+layer*tile.y);
        }
        var enclosed=new java.util.BitSet(tiles.size());
        for (int i=0;i<tiles.size();i++) {
            Tile t=tiles.get(i);
            if (t.x==0 || t.x==w-1 || t.y==0 || t.y==h-1 || t.z==0 || t.z==d-1) continue;
            int p=t.x+w*t.z+layer*t.y;
            if (opaque.get(p-1) && opaque.get(p+1) && opaque.get(p-w) && opaque.get(p+w)
                    && opaque.get(p-layer) && opaque.get(p+layer)) enclosed.set(i);
        }
        return enclosed;
    }
    private final long token;
    private final List<View> designs;
    private int index;
    private int part=-1;
    private boolean capture,submitted,rated;
    private final java.util.ArrayDeque<String> history=new java.util.ArrayDeque<>();
    private ButtonWidget room,previous,roofButton,useButton,upvote,downvote;

    public void inherit(DesignPreviewScreen old) {
        if (!old.submitted) return;
        history.addAll(old.history);
        yaw=old.yaw;
        pitch=old.pitch;
        zoom=old.zoom;
        if (!designs.get(0).recipe.isEmpty() && old.part>=0 && old.part<parts().size()) part=old.part;
    }

    private com.google.gson.JsonArray parts() {
        return JsonParser.parseString(designs.get(index).recipe).getAsJsonObject().getAsJsonArray("buildings");
    }

    private void remember() {
        String recipe=designs.get(index).recipe;
        if (!recipe.isEmpty() && !recipe.equals(history.peek())) {
            history.push(recipe);
            if (history.size()>8) history.removeLast();
        }
        submitted=true;
    }

    private void load(String json) {
        if (json.length()>8192) {
            if (client.player!=null) client.player.sendMessage(Text.translatable("message.neurolink.draft_invalid"),false);
            return;
        }
        var buf=PacketByteBufs.create();
        buf.writeString(json,8192);
        buf.writeLong(token);
        buf.writeByte(index);
        submitted=true;
        ClientPlayNetworking.send(ModNetworking.DESIGN_LOAD,buf);
    }

    private void changeRoom(String key) {
        if (part<0) return;
        var root=JsonParser.parseString(designs.get(index).recipe).getAsJsonObject();
        var obj=root.getAsJsonArray("buildings").get(part).getAsJsonObject();
        var choices=key.equals("use") ? List.of("home","library","forge","tavern","kitchen","apothecary",
                "bakery","cartographer","weaver","chapel","study") :
                List.of("gable","hip","cross_gable","gambrel","mansard","pyramid","cone","dome","curved","flat","shed","butterfly");
        String old=obj.has(key)?obj.get(key).getAsString():choices.get(0);
        obj.addProperty(key,choices.get((choices.indexOf(old)+1)%choices.size()));
        remember();
        load(root.toString());
    }
    private ButtonWidget save;
    private final List<ButtonWidget> controls=new ArrayList<>();
    private int slice=0;
    private static final List<String> STYLES=List.of("medieval","gothic","modern","cyberpunk",
            "japanese","chinese","fantasy","industrial","village");

    private void revise(String field) {
        var root=JsonParser.parseString(designs.get(index).recipe).getAsJsonObject();
        switch (field) {
            case "style" -> {
                String old=root.has("style") ? root.get("style").getAsString() : "medieval";
                root.addProperty("style",STYLES.get((STYLES.indexOf(old)+1)%STYLES.size()));
            }
            case "seed" -> root.addProperty("seed",System.nanoTime());
            default -> root.addProperty(field, root.has(field) && !root.get(field).getAsBoolean());
        }
        remember();
        load(root.toString());
    }
    private float yaw=-28,pitch=19,zoom=1.18f;

    private DesignPreviewScreen(long token,List<View> designs) {
        super(Text.translatable("gui.neurolink.design_preview"));
        this.token=token;
        this.designs=designs;
    }

    public static DesignPreviewScreen read(PacketByteBuf buf) {
        long token=buf.readLong();
        int count=buf.readVarInt();
        if (count<1 || count>3) throw new IllegalArgumentException("Invalid preview count");
        List<View> views=new ArrayList<>();
        for (int i=0;i<count;i++) {
            int cost=buf.readVarInt();
            String recipe=buf.readString(8192);
            int n=buf.readVarInt();
            if (n<1 || n>65536) throw new IllegalArgumentException("Invalid preview size");
            int w=1,h=1,d=1;
            List<Tile> tiles=new ArrayList<>();
            for (int j=0;j<n;j++) {
                int x=buf.readUnsignedByte(),y=buf.readUnsignedByte(),z=buf.readUnsignedByte();
                BlockState state=Block.getStateFromRawId(buf.readVarInt());
                if (state.isAir()) continue;
                tiles.add(new Tile(x,y,z,state));
                w=Math.max(w,x+1);
                h=Math.max(h,y+1);
                d=Math.max(d,z+1);
            }
            views.add(new View(cost,recipe,tiles,w,h,d,enclosedTiles(tiles,w,h,d)));
        }
        return new DesignPreviewScreen(token,views);
    }

    @Override protected void init() {
        controls.clear();
        int y=28;
        for (String key:List.of("style","interior","landscape","seed")) {
            var button=addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.design_"+key),
                    b->revise(key)).dimensions(6,y,62,16).build());
            controls.add(button);
            button.setTooltip(Tooltip.of(Text.translatable("gui.neurolink.design_revise")));
            y+=19;
        }
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.design_slice"),
                b->{slice=slice+5<designs.get(index).height ? slice+5 : 0; pitch=slice==0?19:68;}).dimensions(6,y,62,16).build());
        if (com.neurolink.client.ClientAiBuildState.isAuthReady()) {
            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.edit_ai"),
                    b->client.setScreen(new Revision(new byte[0]))).dimensions(width-78,28,72,16).build());
        }
        room=addDrawableChild(ButtonWidget.builder(Text.empty(),b->{
            part=part+1>=parts().size()?-1:part+1;
        }).dimensions(width-78,47,72,16).build());
        controls.add(room);
        for (String key:List.of("roof","use")) {
            var button=addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink."+key),
                    b->changeRoom(key)).dimensions(width-78,key.equals("roof")?66:85,72,16).build());
            if (key.equals("roof")) roofButton=button;
            else useButton=button;
            controls.add(button);
        }
        previous=addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.previous"),
                b->{if (!history.isEmpty()) load(history.pop());}).dimensions(width-78,104,72,16).build());
        if (com.neurolink.client.ClientAiBuildState.isAuthReady() && com.neurolink.client.ClientAiBuildState.visionEnabled) {
            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.review_image"),b->
                client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(yes->{
                    capture=yes;
                    client.setScreen(this);
                },Text.translatable("gui.neurolink.vision_title"),Text.translatable("gui.neurolink.review_consent"))))
                .dimensions(width-78,123,72,16).build());
        }
        for (int i=0;i<2;i++) {
            boolean liked=i==0;
            var button=addDrawableChild(ButtonWidget.builder(Text.literal(liked?"+":"−"),b->{
                var data=PacketByteBufs.create();
                data.writeLong(token);
                data.writeByte(index);
                data.writeBoolean(liked);
                ClientPlayNetworking.send(ModNetworking.DESIGN_RATE,data);
                rated=true;
            }).dimensions(6+i*32,123,30,16).build());
            if (liked) upvote=button;
            else downvote=button;
            button.setTooltip(Tooltip.of(Text.translatable("gui.neurolink.rate")));
            controls.add(button);
        }
        save=addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.save_recipe"),
                b->saveRecipe()).dimensions(width-78,4,72,16).build());
        int w=Math.min(106,(width-24)/3),left=(width-3*w-8)/2;
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.design_next"),
                b->{part=-1;slice=0;index=(index+1)%designs.size(); save.setMessage(Text.translatable("gui.neurolink.save_recipe"));}).dimensions(left,height-27,w,20).build()).active=designs.size()>1;
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.design_apply"),
                b->choose(index)).dimensions(left+w+4,height-27,w,20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.back"),b->close())
                .dimensions(left+w*2+8,height-27,w,20).build());
    }

    private final class Revision extends Screen {
        private final byte[] image;
        Revision(byte[] image) { super(Text.translatable("gui.neurolink.edit_ai")); this.image=image; }

        @Override protected void init() {
            int w=Math.min(360,width-24),x=(width-w)/2,y=height/2;
            var field=addDrawableChild(new net.minecraft.client.gui.widget.TextFieldWidget(
                    textRenderer,x,y-14,w,20,title));
            field.setMaxLength(500);
            setInitialFocus(field);
            var send=addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink.edit_send"),b->{
                var data=PacketByteBufs.create();
                data.writeLong(token);
                data.writeByte(index);
                data.writeString(field.getText(),500);
                data.writeByte(part);
                data.writeByteArray(image);
                remember();
                ClientPlayNetworking.send(ModNetworking.DESIGN_EDIT,data);
                client.setScreen(DesignPreviewScreen.this);
            }).dimensions(x,y+14,w/2-2,20).build());
            send.active=false;
            field.setChangedListener(text->send.active=!text.isBlank());
            if (image.length>0) field.setText(Text.translatable("gui.neurolink.review_instruction").getString());
            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.back"),b->close())
                    .dimensions(x+w/2+2,y+14,w/2-2,20).build());
        }

        @Override public void close() { client.setScreen(DesignPreviewScreen.this); }
        @Override public boolean shouldPause() { return false; }

        @Override public void render(DrawContext context,int mouseX,int mouseY,float delta) {
            context.fill(0,0,width,height,0xff071520);
            context.drawCenteredTextWithShadow(textRenderer,Text.translatable("gui.neurolink.edit_help"),
                    width/2,height/2-36,0xff61eee1);
            super.render(context,mouseX,mouseY,delta);
        }
    }

    private void saveRecipe() {
        try {
            var dir=client.runDirectory.toPath().resolve("neurolink/blueprints");
            java.nio.file.Files.createDirectories(dir);
            var file=dir.resolve("design-"+System.currentTimeMillis()+".nlbuild");
            java.nio.file.Files.writeString(file,designs.get(index).recipe,java.nio.file.StandardOpenOption.CREATE_NEW);
            client.player.sendMessage(Text.literal(file.toString()),false);
            save.setMessage(Text.translatable("gui.neurolink.recipe_saved"));
        } catch (java.io.IOException failure) {
            save.setMessage(Text.translatable("gui.neurolink.recipe_failed"));
        }
    }

    private void choose(int value) {
        var buf=PacketByteBufs.create();
        buf.writeLong(token);
        buf.writeByte(value);
        ClientPlayNetworking.send(ModNetworking.DESIGN_CHOICE,buf);
        client.setScreen(new AiBuildTerminalScreen());
    }

    @Override public void close() { choose(-1); }
    @Override public boolean shouldPause() { return false; }

    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if (button!=0) return false;
        yaw+=dx;
        pitch=Math.max(-85,Math.min(85,pitch+(float)dy));
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double amount) {
        zoom=Math.max(.4f,Math.min(4,zoom+(float)amount*.1f));
        return true;
    }

    @Override public void render(DrawContext context,int mx,int my,float delta) {
        context.fill(0,0,width,height,0xff071520);
        View view=designs.get(index);
        save.visible=!view.recipe.isBlank();
        for (var button:controls) button.visible=save.visible;
        previous.visible=!history.isEmpty();
        if (save.visible) {
            room.setMessage(part<0 ? Text.translatable("gui.neurolink.all_rooms") : Text.literal(
                    (part+1)+" / "+parts().size()));
            if (part>=0) {
                var obj=parts().get(part).getAsJsonObject();
                String label=obj.has("id")?obj.get("id").getAsString():"main";
                if (obj.has("use")) label+=" · "+obj.get("use").getAsString();
                room.setTooltip(Tooltip.of(Text.literal(label)));
            } else room.setTooltip(null);
            roofButton.active=useButton.active=part>=0;
            upvote.active=downvote.active=!rated;
        }
        context.drawCenteredTextWithShadow(textRenderer,title.copy().append("  "+(index+1)+" / "+designs.size()
                +"   ·   "+view.tiles.size()+"   ·   "+view.cost+" NL"),width/2,9,0xff61eee1);
        context.enableScissor(0,24,width,height-46);
        var matrices=context.getMatrices();
        matrices.push();
        float scale=zoom*Math.min(width,height-72)/(float)Math.sqrt(view.width*view.width+
                view.height*view.height+view.depth*view.depth);
        matrices.translate(width*.5,height*.5-11,140);
        matrices.scale(scale,-scale,scale);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitch));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
        matrices.translate(-view.width*.5,-view.height*.5,-view.depth*.5);
        var renderer=client.getBlockRenderManager();
        var buffers=client.getBufferBuilders().getEntityVertexConsumers();
        for (int i=0;i<view.tiles.size();i++) {
            Tile tile=view.tiles.get(i);
            if (slice>0 && tile.y>=slice) continue;
            if (view.enclosed.get(i) && tile.y!=slice-1) continue;
            matrices.push();
            matrices.translate(tile.x,tile.y,tile.z);
            renderer.renderBlockAsEntity(tile.state,matrices,buffers,
                    LightmapTextureManager.MAX_LIGHT_COORDINATE,OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
        buffers.draw();
        matrices.pop();
        context.disableScissor();
        if (capture && client.currentScreen==this) {
            capture=false;
            context.draw();
            try {
                byte[] jpeg=DesignReferences.preview(client.getFramebuffer(),height);
                client.setScreen(new Revision(jpeg));
            } catch (java.io.IOException | RuntimeException failed) {
                if (client.player!=null) client.player.sendMessage(Text.translatable("message.neurolink.draft_invalid"),false);
            }
            return;
        }
        context.drawCenteredTextWithShadow(textRenderer,Text.translatable("gui.neurolink.design_hint"),
                width/2,height-42,0xffa1c1ce);
        super.render(context,mx,my,delta);
    }
}
