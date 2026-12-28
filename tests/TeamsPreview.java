package local.cue;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Locale;
import javax.imageio.ImageIO;
public final class TeamsPreview {
    static void caption(Graphics2D g,String text,int x,int y,int size,boolean bold,int color){
        g.setFont(new Font("Microsoft YaHei",bold?Font.BOLD:Font.PLAIN,size));g.setColor(new Color(color,true));g.drawString(text,x,y);
    }
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        BufferedImage source=Replay.load(345),card=new BufferedImage(1152,1232,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=card.createGraphics();g.setColor(new Color(0x081621));g.fillRect(0,0,1152,1232);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        caption(g,"同一杆，换边看首碰",40,70,42,true,0xffeffbff);
        caption(g,"台球瞄线  1.1     /     录屏  05:45",749,62,23,true,0xff9ebbc9);
        Vision.Read r=Replay.inspect(source);Physics.Result p=Physics.solve(r,1);
        for(int i=0;i<2;i++){
            int x=i==0?39:595;
            int choice=i==0?Teams.RIGHT:Teams.LEFT;
            Teams t=new Teams(r,choice,p);
            String seat=i==0?"我在右侧":"我在左侧";
            caption(g,seat+"  ·  "+Teams.NAMES[t.group],x,143,26,true,0xffc2dce8);
            caption(g,t.message,x,194,32,true,t.alert?Teams.THEIR:Teams.OUR);
            BufferedImage shot=Render.paint(source,r,p,t);
            g.drawImage(shot,x,221,x+518,1151,101,306,619,1236,null);
        }
        g.setColor(new Color(Teams.OUR));g.fillOval(44,1184,16,16);
        caption(g,"我方球",77,1201,24,true,0xffeffbff);
        g.setColor(new Color(Teams.THEIR));g.fillRoundRect(247,1188,26,8,7,7);
        caption(g,"对方球",292,1201,24,true,0xffeffbff);
        g.setColor(new Color(Teams.BLACK));g.setStroke(new BasicStroke(4));g.drawOval(452,1184,16,16);
        caption(g,"黑八",486,1201,24,true,0xffeffbff);
        caption(g,"同一帧离线绘制，进袋结果为估算",722,1201,23,false,0xffa0bdc9);
        g.dispose();ImageIO.write(card,"png",new File("out/team.png"));
    }
}
