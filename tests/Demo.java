package local.cue;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.*;
import java.util.Locale;

public class Demo {
    static final int WHITE=0xffeaf6f9,MUTED=0xffa4bcc7,GREEN=0xff63ebce,CORAL=0xffff9892;
    static final String[] titles={"直击中袋","碰库勾球","碰库后连撞","误判示例"};
    static final String[] facts={"蓝球向右侧中袋滚动","白球碰左库，随后撞上紫球","白球碰底库，随后撞上橙球","白球碰库后沿左边走，没有落袋"};
    static final int[] times={343,357,47,397};
    static void text(Graphics2D g,String str,int x,int y,int size,boolean bold,int c){
        g.setFont(new Font("Microsoft YaHei",bold?1:0,size));g.setColor(new Color(c,true));g.drawString(str,x,y);
    }
    static void tag(Graphics2D g,int c,int x,String label,boolean dash){
        g.setColor(new Color(c,true));g.setStroke(new BasicStroke(4.5f,1,1,2,dash?new float[]{9,9}:null,0));g.drawLine(x,1343,x+46,1343);
        text(g,label,x+62,1353,26,false,WHITE);
    }
    public static void main(String[] a)throws Exception{
        Locale.setDefault(Locale.ROOT);File dir=new File("out/movie");dir.mkdirs();
        for(int i=0;i<4;i++){
            Scene scene=new Scene();
            for(int k=0;k<60;k++){
                int id=i*60+k;BufferedImage b=Replay.load(id);Vision.Read r=Replay.inspect(b);
                Physics.Result p=scene.update(r,1);
                if(p!=null)r.table=scene.table();
                BufferedImage table=Render.paint(b,r,p);
                BufferedImage frame=new BufferedImage(720,1440,BufferedImage.TYPE_INT_RGB);
                Graphics2D g=frame.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setColor(new Color(0x081621));g.fillRect(0,0,720,1440);
                int time=times[i]+k/12;
                text(g,String.format("0%d   /   04     录屏回放      %02d:%02d",i+1,time/60,time%60),43,48,24,true,i==3?CORAL:GREEN);
                text(g,"台球瞄线   1.0",507,48,24,true,MUTED);
                text(g,titles[i],42,110,40,true,WHITE);
                g.drawImage(table,43,145,677,1283,101,306,619,1236,null);
                String msg=p!=null?"中力估算    "+p.verdict():"出杆后    原画面";

                g.setFont(new Font("Microsoft YaHei",Font.BOLD,25));
                int length=g.getFontMetrics().stringWidth(msg);
                if(length<360)text(g,msg,674-length,107,25,true,i==3?CORAL:GREEN);
                tag(g,Ink.CUE,50,"白球",false);tag(g,Ink.OBJ,249,"目标球",false);tag(g,Ink.NEXT,464,"后续碰撞",true);
                text(g,p!=null?"根据瞄准短线推算，出杆后隐藏轨迹。":facts[i],46,1410,26,false,i==3?CORAL:MUTED);
                g.dispose();
                ImageIO.write(frame,"png",new File(dir,String.format("%03d.png",id)));
            }
        }
    }
}
