package com.neurolink.client.screen;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Decode a bounded raster and re-encode only its pixels, stripping file metadata. */
final class DesignReferences {
    static List<byte[]> thumbnails(List<Path> paths) throws IOException {
        if (paths.isEmpty() || paths.size()>3) throw new IOException();
        List<byte[]> images=new ArrayList<>();
        for (Path path:paths) {
            if (!Files.isRegularFile(path) || Files.size(path)>12*1024*1024) throw new IOException();
            try (var input=ImageIO.createImageInputStream(path.toFile())) {
                if (input==null) throw new IOException();
                var readers=ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw new IOException();
                var reader=readers.next();
                try {
                    reader.setInput(input);
                    String format=reader.getFormatName();
                    if (!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg")) throw new IOException();
                    int w=reader.getWidth(0), h=reader.getHeight(0);
                    if (w<=0 || h<=0 || (long)w*h>24_000_000L) throw new IOException();
                    var params=reader.getDefaultReadParam();
                    int step=Math.max(1,Math.max(w,h)/768);
                    params.setSourceSubsampling(step,step,0,0);
                    BufferedImage raw=reader.read(0,params);
                    images.add(encode(raw,24000/paths.size()));
                } finally { reader.dispose(); }
            }
        }
        return images;
    }

    static byte[] preview(net.minecraft.client.gl.Framebuffer buffer,int scaledHeight) throws IOException {
        try (var image=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(buffer)) {
            int w=image.getWidth(),h=image.getHeight();
            int top=(24*h+scaledHeight-1)/scaledHeight,end=(scaledHeight-46)*h/scaledHeight;
            if (end<=top || w<1) throw new IOException();
            int step=Math.max(1,Math.max(w,end-top)/768);
            var rgb=new BufferedImage(w/step,(end-top)/step,BufferedImage.TYPE_INT_RGB);
            for (int y=0;y<rgb.getHeight();y++) for (int x=0;x<rgb.getWidth();x++) {
                int abgr=image.getColor(x*step,top+y*step);
                rgb.setRGB(x,y,((abgr&255)<<16)|(abgr&0xff00)|((abgr>>>16)&255));
            }
            return encode(rgb,24000);
        }
    }

    private static byte[] encode(BufferedImage raw,int limit) throws IOException {
        int longest=Math.max(raw.getWidth(),raw.getHeight());
        for (int pixels:new int[]{384,256,192,128,96,64}) {
            float scale=Math.min(1f,(float)pixels/longest);
            var resized=new BufferedImage(Math.max(1,Math.round(raw.getWidth()*scale)),
                    Math.max(1,Math.round(raw.getHeight()*scale)),BufferedImage.TYPE_INT_RGB);
            var graphics=resized.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(raw,0,0,resized.getWidth(),resized.getHeight(),null);
            } finally { graphics.dispose(); }
            var out=new ByteArrayOutputStream();
            if (ImageIO.write(resized,"jpg",out) && out.size()<=limit) return out.toByteArray();
        }
        throw new IOException();
    }
}
