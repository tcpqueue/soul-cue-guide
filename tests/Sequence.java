package local.cue;
import java.io.*;
import java.nio.*;
import java.util.*;
/** Test-only compact detections for offline replay. No images stored in the cache. */
public final class Sequence {
    static void write(DataOutputStream o,Vision.Read r)throws IOException{
        o.writeBoolean(r.table!=null);if(r.table==null)return;
        o.writeDouble(r.table.x);o.writeDouble(r.table.y);o.writeDouble(r.table.sx);o.writeDouble(r.table.sy);
        o.writeBoolean(r.aim);o.writeInt(r.cue);o.writeInt(r.target);o.writeInt(r.left);o.writeInt(r.right);
        o.writeDouble(r.angle);o.writeDouble(r.normal);o.writeDouble(r.quality);
        o.writeBoolean(r.ghost!=null);
        if(r.ghost!=null){o.writeDouble(r.ghost.x);o.writeDouble(r.ghost.y);o.writeDouble(r.ghost.score);}
        o.writeInt(r.balls.size());
        for(Vision.Dot d:r.balls){
            o.writeDouble(d.x);o.writeDouble(d.y);o.writeDouble(d.score);o.writeDouble(d.white);o.writeInt(d.group);
            o.writeDouble(d.hue);o.writeDouble(d.brightness);o.writeDouble(d.chroma);
        }
    }
    static Vision.Read read(DataInputStream in)throws IOException{
        Vision.Read r=new Vision.Read();
        if(!in.readBoolean())return r;
        r.table=new Vision.Table(in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble());
        r.aim=in.readBoolean();r.cue=in.readInt();r.target=in.readInt();r.left=in.readInt();r.right=in.readInt();
        r.angle=in.readDouble();r.normal=in.readDouble();r.quality=in.readDouble();
        if(in.readBoolean()){r.ghost=new Vision.Dot(in.readDouble(),in.readDouble());r.ghost.score=in.readDouble();}
        int count=in.readInt();
        for(int i=0;i<count;i++){
            Vision.Dot d=new Vision.Dot(in.readDouble(),in.readDouble());d.score=in.readDouble();d.white=in.readDouble();d.group=in.readInt();
            d.hue=in.readDouble();d.brightness=in.readDouble();d.chroma=in.readDouble();r.balls.add(d);
        }
        return r;
    }
    public static void main(String[] args)throws Exception{
        Process ff=new ProcessBuilder(args[0],"-v","error","-i",args[1],"-an","-vf","fps=25:start_time=0:round=up","-pix_fmt","bgra","-f","rawvideo","-").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        Vision v=new Vision();int[] argb=new int[720*1600];byte[] data=new byte[argb.length*4];
        IntBuffer ints=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();int n=0;
        try(InputStream in=ff.getInputStream();DataOutputStream o=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[2])))){
            while(in.readNBytes(data,0,data.length)==data.length){
                ints.position(0);ints.get(argb);write(o,v.analyze(argb,720,1600,true));n++;
                if(n%500==0){o.flush();System.out.println("Frames "+n);}
            }
        }
        if(ff.waitFor()!=0)throw new IOException("FFmpeg");
        System.out.println("Complete "+n);
    }
}
