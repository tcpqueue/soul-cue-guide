package local.cue;
import java.io.*;import java.awt.image.BufferedImage;import javax.imageio.ImageIO;import java.util.Locale;
public class Replay{
    static final Vision vision=new Vision();
    static final File base=new File(System.getProperty("frames","../frames"));
    static BufferedImage load(int n)throws Exception{return ImageIO.read(new File(base,String.format("%03d.jpg",n)));}
    static Vision.Read inspect(BufferedImage b){
        int w=b.getWidth(),h=b.getHeight();
        return vision.analyze(b.getRGB(0,0,w,h,null,0,w),w,h);
    }
    static String point(Vision.Read r,Vision.Dot d){return String.format("%.1f,%.1f",d.x+r.table.x,d.y+r.table.y);}
    public static void main(String[] args)throws Exception{
      Locale.setDefault(Locale.ROOT);int tables=0,ghosts=0,aims=0;
      for(int a=0;a<(args.length==0?413:args.length);a++){
        int n=args.length==0?a:Integer.parseInt(args[a]);
        BufferedImage b=load(n);
        Vision.Read r=inspect(b);
        if(r.table!=null)tables++;
        if(r.ghost!=null)ghosts++;
        if(r.aim)aims++;
        System.out.printf("%03d %s n%2d ",n,r.table==null?"-":(r.ghost==null?"_":(r.aim?"Y":"?")),r.balls.size());
        if(r.ghost!=null)System.out.printf("G%s %.2f ",point(r,r.ghost),r.ghost.score);
        if(r.cue>=0)System.out.printf("C%s %.2f/%.2f a%.1f ",point(r,r.balls.get(r.cue)),r.stick,r.guide,Math.toDegrees(r.angle));
        if(r.target>=0)System.out.printf("T%s %.2f ",point(r,r.balls.get(r.target)),Math.toDegrees(r.normal));
        System.out.println();
        if(args.length>0&&r.table!=null){
            System.out.printf("table %.1f %.1f %.4f %.4f\n",r.table.x,r.table.y,r.table.sx,r.table.sy);
            for(Vision.Dot d:r.balls)System.out.printf("%s(%.0f/%.2f) ",point(r,d),d.score,d.white);
            System.out.println();
        }
      }
      System.out.printf("table %d ghost %d aim %d%n",tables,ghosts,aims);
    }
}
