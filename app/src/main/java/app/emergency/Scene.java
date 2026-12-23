package app.emergency;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

import static app.emergency.Palette.*;

/** Vector landscape. Coordinates use a 360-unit wide viewport anchored to the waterline. */
final class Scene extends Drawable {
    private final Palette theme;
    private final boolean preview;
    private final float radius;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random random = new Random();
    private Canvas c;
    private int deep, middle, far;
    Scene(Palette theme, boolean preview, float radius) {
        this.theme = theme;
        this.preview = preview;
        this.radius = radius;
    }

    private void color(int value) {
        p.setShader(null);
        p.setColor(value);
        p.setStyle(Paint.Style.FILL);
    }
    private void dot(float x, float y, float r, int col) {
        color(col);
        c.drawCircle(x,y,r,p);
    }
    private void rect(float x,float y,float w,float h,int col) {
        color(col);
        c.drawRect(x,y,x+w,y+h,p);
    }
    private void polygon(int col, float... points) {
        color(col);
        path.rewind();
        path.moveTo(points[0],points[1]);
        for (int i=2;i<points.length;i+=2) path.lineTo(points[i],points[i+1]);
        path.close();
        c.drawPath(path,p);
    }
    private void glow(float x,float y,float r,int tint) {
        color(Color.WHITE);
        p.setShader(new RadialGradient(x,y,r,tint,tint & 0xffffff, Shader.TileMode.CLAMP));
        c.drawCircle(x,y,r,p);
    }
    private void sparkle(float x,float y,float r,int col) {
        polygon(col,x,y-r,x+r*.2f,y-r*.2f,x+r*.78f,y,x+r*.2f,y+r*.2f,x,y+r,
                x-r*.2f,y+r*.2f,x-r*.78f,y,x-r*.2f,y-r*.2f);
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        c = canvas;
        c.save();
        path.rewind();
        path.addRoundRect(new RectF(b),radius,radius,Path.Direction.CW);
        c.clipPath(path);
        float scale = Math.min(b.width()/360f,b.height()/168f);
        float h = b.height()/scale;
        c.drawColor(theme.deep);
        c.translate(b.right-360*scale,b.top);
        c.scale(scale,scale);
        c.translate(0,h-180);
        random.setSeed(615);
        deep = theme.deep;
        middle = mix(theme.sky,deep,.18f);
        far = mix(theme.horizon,theme.sky,.48f);
        color(Color.WHITE);
        p.setShader(new LinearGradient(0,Math.min(0,180-h),0,152,
                new int[]{deep,theme.sky,theme.horizon,theme.sun},new float[]{0,.38f,.78f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,Math.min(0,180-h),360,180,p);
        boolean moon = theme == MIDNIGHT || theme == GRAPHITE;
        if (moon) {
            for (int i=0;i<69;i++)
                dot(random.nextFloat()*360,random.nextFloat()*113,random.nextFloat()*.85f+.23f,0xadfffaff);
            sparkle(197,29,3,0xeaffeffa);
            sparkle(235,64,4,0xeaffeffa);
            sparkle(310,53,3,0xffe2eaff);
            sparkle(332,95,2,0xffe2eaff);
        } else {
            for (int i=0;i<12;i++) {
                float x=random.nextFloat()*360, y=52+random.nextFloat()*58;
                color(0x24fff3df);
                c.drawRoundRect(x,y,x+18+random.nextFloat()*44,y+1.9f,2,2,p);
            }
        }
        float x = preview ? 240 : 272;
        float y = preview ? 61 : 81;
        glow(x,y,55,0x50fff7c9);
        if (theme == MIDNIGHT) {
            path.rewind();
            path.addCircle(x,y,17,Path.Direction.CW);
            Path cut = new Path();
            cut.addCircle(x+7,y-6,15.6f,Path.Direction.CW);
            path.op(cut,Path.Op.DIFFERENCE);
            color(0xfffff5ce);
            c.drawPath(path,p);
            sparkle(x+12,y-10,4,0xfffff8db);
        } else {
            dot(x,y,preview ? 23 : 18,0xffffefd0);
            if (theme != GRAPHITE) birds(x-46,y-12);
        }

        if (theme == GRAPHITE) city();
        else {
            polygon(far,0,104,54,86,108,113,162,93,185,102,212,86,246,110,259,107,282,118,339,81,360,100,360,149,0,149);
            if (theme == BLOSSOM) {
                polygon(middle,100,143,176,116,204,97,217,79,232,79,257,106,300,124,350,143);
                polygon(0xfff6dced,194,104,217,79,232,79,254,103,239,96,239,101,227,91,220,101,217,95,207,103,209,96);
            }
            polygon(middle,0,124,45,98,108,120,158,108,219,126,257,132,286,122,327,115,360,99,360,150,0,150);
            if (theme == MIDNIGHT || theme == FOREST) {
                for (int i=0;i<135;i++) {
                    float tx=random.nextFloat()*360;
                    pine(tx,138-Math.abs(tx-247)*.09f,4+random.nextFloat()*12,middle);
                }
            }
        }
        water(x);
        polygon(deep,0,117,51,134,125,128,184,144,214,155,146,170,192,180,0,180);
        polygon(deep,360,120,315,135,289,140,269,148,329,155,297,162,256,176,236,180,360,180);
        if (theme == FOREST || theme == MIDNIGHT) {
            for (int i=0;i<32;i++) {
                float tx=128+random.nextFloat()*72;
                pine(tx,142+(tx-145)*.2f,10+random.nextFloat()*32,deep);
            }
            for (int i=0;i<20;i++) {
                float tx=291+random.nextFloat()*70;
                pine(tx,144-(tx-291)*.18f,9+random.nextFloat()*22,deep);
            }
            pine(343,136,68,deep);
            pine(321,138,43,deep);
            pine(193,149,38,deep);
            if (theme == MIDNIGHT) cabin();
            else pine(302,145,54,deep);
        } else if (theme == SUNSET) lighthouse();
        else if (theme == BLOSSOM) flowers();
        else if (theme == OCEAN) sail();
        if (!preview) {
            color(Color.WHITE);
            p.setShader(new LinearGradient(0,0,268,0,new int[]{deep,deep,deep & 0xffffff},
                    new float[]{0,.47f,1},Shader.TileMode.CLAMP));
            c.drawRect(0,180-h,360,180,p);
            color(Color.WHITE);
            p.setShader(new LinearGradient(0,90,0,180,deep & 0xffffff,0x60000000 | deep & 0xffffff,Shader.TileMode.CLAMP));
            c.drawRect(0,90,360,180,p);
        }
        c.restore();
        c = null;
    }

    private void birds(float x,float y) {
        for (int i=0;i<3;i++) {
            float dx=x+i*13, dy=y+(i==1 ? -7 : i*2);
            polygon(deep,dx-5,dy-2,dx,dy,dx+5,dy-2,dx,dy+1.8f);
        }
    }
    private void water(float x) {
        color(Color.WHITE);
        p.setShader(new LinearGradient(0,134,0,180,theme.horizon,theme.sky,Shader.TileMode.CLAMP));
        c.drawRect(0,134,360,180,p);
        for (int i=0;i<72;i++) {
            float y=135+random.nextFloat()*43;
            rect(120+random.nextFloat()*230,y,4+random.nextFloat()*15,.8f,0x45fdf4ff);
        }
        for (int i=0;i<22;i++) {
            float w=3+random.nextFloat()*18;
            rect(x-w/2+random.nextFloat()*11-7,135+i*1.6f,w,.9f,0x9dfff2cd);
        }
    }
    private void pine(float x,float y,float h,int col) {
        rect(x-h*.02f,y-h*.6f,h*.04f,h*.6f,col);
        for (int n=0;n<4;n++) {
            float w=h*(.082f+.027f*n), top=y-h+n*.16f*h;
            polygon(col,x,top,x+w,top+h*.38f,x,top+h*.33f,x-w,top+h*.38f);
        }
    }
    private void cabin() {
        rect(276,127,28,19,deep);
        polygon(deep,271,128,284,115,299,115,309,128);
        rect(297,112,3,9,deep);
        polygon(0xffa9b1ec,271,128,284,115,285,116,273,128);
        rect(281,131,5,6,0xffffd88e);
        rect(295,131,4,5,0xffffd88e);
        glow(283,134,10,0x88ffb352);
        glow(297,134,9,0x77ffb352);
    }
    private void lighthouse() {
        polygon(deep,298,143,303,100,313,100,319,143);
        rect(300,99,16,3,deep);
        rect(302,89,12,11,deep);
        rect(304,91,8,6,0xfffffaaf);
        polygon(deep,298,90,308,82,318,90);
        polygon(0x55fffcc1,304,91,230,82,230,101,304,97);
        glow(307,94,15,0x99ffec99);
        polygon(theme.sun,302,110,314,110,315,116,301,116);
    }
    private void sail() {
        float x=preview ? 242 : 261;
        polygon(deep,x-21,141,x+20,141,x+12,147,x-14,147);
        rect(x,102,1.4f,39,deep);
        polygon(0xfffff3d9,x-2,104,x-2,138,x-22,138);
        polygon(0xfffcac79,x+3,111,x+15,138,x+3,138);
    }
    private void flowers() {
        polygon(deep,360,76,326,62,290,55,269,44,290,52,334,57,360,63);
        polygon(deep,338,62,316,80,294,84,318,76,329,59);
        for (int i=0;i<65;i++) {
            float x=274+random.nextFloat()*87;
            float y=(i%3==0 ? 77 : 53)+random.nextFloat()*14-7+(x-290)*.08f;
            if (x<300 && y>70) continue;
            int col = i%3==0 ? 0xfffa8eb0 : i%3==1 ? 0xffffdfdb : 0xffee679f;
            for (int j=0;j<5;j++) dot(x+2.2f*(float)Math.cos(j*1.257),y+2.2f*(float)Math.sin(j*1.257),2,col);
            dot(x,y,.95f,0xffffc484);
        }
        for(int i=0;i<15;i++) dot(245+random.nextFloat()*112,84+random.nextFloat()*46,1.6f,0xffffbed9);
    }
    private void city() {
        for (int layer=0;layer<2;layer++) {
            for (int x=0;x<360;) {
                int w=9+random.nextInt(15), h=14+random.nextInt(31)+layer*4;
                if (x>300 || x<205) h+=random.nextInt(36);
                rect(x,134-h,w,h,layer==0?far:middle);
                if (layer==1) {
                    if (h>65) rect(x+w/2,120-h,1,14,middle);
                    for (int i=3;i<w-1;i+=4) for (int j=4;j<h;j+=6)
                        if(random.nextInt(4)==0) rect(x+i,134-h+j,1.6f,2.5f,0xfff7d18f);
                }
                x+=w+1;
            }
        }
    }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
}
