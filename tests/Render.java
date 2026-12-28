package local.cue;
import java.io.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.Locale;
public class Render extends Ink{
    Graphics2D g;
    public void stroke(double x,double y,double a,double b,int c,float w,boolean d){
        g.setColor(new Color(c,true));g.setStroke(new BasicStroke(w,1,1,2,d?new float[]{9,8}:null,0));
        g.draw(new java.awt.geom.Line2D.Double(x,y,a,b));
    }
    public void circle(double x,double y,double r,int c,float w){
        g.setColor(new Color(c,true));g.setStroke(new BasicStroke(w));
        g.draw(new java.awt.geom.Ellipse2D.Double(x-r,y-r,2*r,2*r));
    }
    public static BufferedImage paint(BufferedImage b,Vision.Read r,Physics.Result p){
        return paint(b,r,p,null);
    }
    public static BufferedImage paint(BufferedImage b,Vision.Read r,Physics.Result p,Teams t){
        BufferedImage dest=new BufferedImage(b.getWidth(),b.getHeight(),BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dest.createGraphics();g.drawImage(b,0,0,null);
        g.setComposite(AlphaComposite.SrcOver.derive(.77f));
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        if(p!=null){
          g.translate(r.table.x+.5,r.table.y+.5);g.scale(r.table.sx,r.table.sy);
          java.awt.geom.Area region=new java.awt.geom.Area(new Rectangle(-50,-50,502,912));
          region.subtract(new java.awt.geom.Area(new java.awt.geom.Ellipse2D.Double(p.gx-19,p.gy-19,38,38)));
          g.clip(region);
          Render render=new Render();render.g=g;render.render(p,t);
        }
        g.dispose();return dest;
    }
    public static void main(String[] a)throws Exception{
       Locale.setDefault(Locale.ROOT);
       for(String s:a){
          BufferedImage b=Replay.load(Integer.parseInt(s));
          Vision.Read r=Replay.inspect(b);
          Physics.Result p=Physics.solve(r,1);
          if(p==null)continue;
          BufferedImage after=paint(b,r,p);
          ImageIO.write(after.getSubimage(101,306,518,930),"png",new File("out/"+s+".png"));
          System.out.printf("%s %s %s ",s,p.kind(),p.verdict());
          for(int t=0;t<4;t++){
             r=Replay.inspect(after); p=Physics.solve(r,1);
             if(p==null){System.out.print("lost ");break;}
             System.out.printf("%d/%d/%d ",r.balls.size(),p.pocket,p.contacts);
             after=paint(b,r,p);
          }
          System.out.println();
       }
    }
}
