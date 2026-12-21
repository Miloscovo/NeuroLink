package com.neurolink.client.screen;

import com.neurolink.client.ClientAiBuildState;
import com.neurolink.client.ClientVirtualSpaceState;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** Top-down projection of the active build, with inclusive vertical limits. */
final class ProjectScreen extends Screen {
    private final AiBuildTerminalScreen parent;
    private final BuildBounds bounds=ClientVirtualSpaceState.getActiveBuildBounds();
    private int left,top,scale,w,d,h,x,z,x2,z2,low,high;
    private int[][] colors;
    private boolean dragging,full;

    ProjectScreen(AiBuildTerminalScreen parent) {
        super(Text.translatable("gui.neurolink.workspace"));
        this.parent=parent;
    }
    @Override protected void init() {
        int cx=width/2;
        left=cx-146;
        top=52;
        for (int i=0;i<6;i++) {
            int index=i;
            addDrawableChild(ButtonWidget.builder(Text.literal((i+1)+""),button->{
                var data=PacketByteBufs.create();
                data.writeByte(index);
                ClientPlayNetworking.send(ModNetworking.PROJECT,data);
                client.setScreen(new AiBuildTerminalScreen());
            }).dimensions(left+i*49,24,46,18).build()).active=i!=ClientAiBuildState.project && !ClientAiBuildState.isBusy();
        }
        addDrawableChild(new SliderWidget(cx+6,top,140,18,Text.empty(),ClientAiBuildState.creativity/100.0){
            { updateMessage(); }
            protected void updateMessage() { setMessage(Text.translatable("gui.neurolink.variation",Math.round(value*100))); }
            protected void applyValue() { ClientAiBuildState.creativity=(int)Math.round(value*100); }
        });
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.back"),b->close()).dimensions(cx+6,height-26,140,18).build());
        if (bounds==null || client.world==null) return;
        int size=ClientAiBuildState.maxSize;
        w=Math.min(bounds.width(),size);
        d=Math.min(bounds.depth(),size);
        h=Math.min(bounds.height(),size);
        if (Math.min(w,Math.min(h,d))<1) return;
        scale=Math.max(1,Math.min(144/w,(height-top-32)/d));
        high=h-1;
        colors=new int[w][d];
        var pos=new BlockPos.Mutable();
        for (int i=0;i<w;i++) for (int j=0;j<d;j++) {
            colors[i][j]=0xff122e3b;
            for (int y=h-1;y>=0;y--) {
                pos.set(bounds.originX()+i,bounds.originY()+y,bounds.originZ()+j);
                if (!client.world.isChunkLoaded(pos) || client.world.getBlockState(pos).isAir()) continue;
                colors[i][j]=0xff184556+0x00040706*(y*18/h);
                break;
            }
        }
        for (int i=0;i<4;i++) {
            int dir=i;
            var move=addDrawableChild(ButtonWidget.builder(Text.literal(new String[]{"←","↑","↓","→"}[i]),b->{
                var data=PacketByteBufs.create();
                int step=hasShiftDown()?5:1;
                data.writeByte(dir==0?-step:dir==3?step:0);
                data.writeByte(dir==1?-step:dir==2?step:0);
                ClientPlayNetworking.send(ModNetworking.MOVE_PROJECT,data);
                close();
            }).dimensions(cx+6+i*36,top+110,32,16).build());
            move.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.translatable("gui.neurolink.move_project")));
            move.active=!ClientAiBuildState.isBusy();
        }
        for (int i=0;i<4;i++) {
            int action=i;
            addDrawableChild(ButtonWidget.builder(Text.literal(i%2==0?"−":"+"),b->{
                int step=action%2==0?-1:1;
                if (action<2) low=Math.max(0,Math.min(high,low+step));
                else high=Math.min(h-1,Math.max(low,high+step));
            }).dimensions(cx+6+i%2*116,top+24+i/2*21,24,18).build());
        }
        for (int i=0;i<2;i++) {
            boolean lock=i==1;
            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.neurolink."+(lock?"protect":"restrict")),b->{
                String line=(lock?"#lock ":"#only ")+x+" "+low+" "+z+" "+x2+" "+high+" "+z2;
                if (parent.selectArea(line)) close();
                else full=true;
            }).dimensions(cx+6+i*72,top+71,68,18).build());
        }
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (colors!=null && button==0 && mx>=left && mx<left+w*scale && my>=top && my<top+d*scale) {
            dragging=true;
            x=x2=(int)(mx-left)/scale;
            z=z2=(int)(my-top)/scale;
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if (!dragging) return super.mouseDragged(mx,my,button,dx,dy);
        x2=Math.max(0,Math.min(w-1,(int)(mx-left)/scale));
        z2=Math.max(0,Math.min(d-1,(int)(my-top)/scale));
        return true;
    }
    @Override public boolean mouseReleased(double mx,double my,int button) {
        dragging=false;
        return super.mouseReleased(mx,my,button);
    }
    @Override public void render(DrawContext g,int mx,int my,float delta) {
        g.fill(0,0,width,height,0xff071520);
        g.drawCenteredTextWithShadow(textRenderer,Text.translatable("gui.neurolink.project_no",ClientAiBuildState.project+1),width/2,8,0xff61eee1);
        if (colors!=null) {
            for (int i=0;i<w;i++) for (int j=0;j<d;j++)
                g.fill(left+i*scale,top+j*scale,left+(i+1)*scale,top+(j+1)*scale,colors[i][j]);
            g.fill(left+Math.min(x,x2)*scale,top+Math.min(z,z2)*scale,
                    left+(Math.max(x,x2)+1)*scale,top+(Math.max(z,z2)+1)*scale,0xaaffb24d);
            g.drawCenteredTextWithShadow(textRenderer,"Y min  "+low,width/2+76,top+29,0xffffff);
            g.drawCenteredTextWithShadow(textRenderer,"Y max  "+high,width/2+76,top+50,0xffffff);
            g.drawCenteredTextWithShadow(textRenderer,x+","+z+" → "+x2+","+z2,width/2+76,top+96,0xff61eee1);
        }
        g.drawCenteredTextWithShadow(textRenderer,Text.translatable(full?"message.neurolink.region_invalid":
                colors!=null?"gui.neurolink.drag_area":"gui.neurolink.empty_project"),left+72,height-22,0xffb4d9ed);
        super.render(g,mx,my,delta);
    }
    @Override public void close() { client.setScreen(parent); }
    @Override public boolean shouldPause() { return false; }
}
