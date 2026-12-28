package local.cue;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Offline test helper for the supplied 720 x 1600 recordings. Save small meter strips + centroids only. */
public final class PowerCapture {
    static void window(String ff,File movie,double start,double end,File output)throws Exception{
        String from=String.format(Locale.ROOT,"%.3f",start);
        Process p=new ProcessBuilder(ff,"-hide_banner","-nostats","-threads","2","-ss",from,"-i",movie.getAbsolutePath(),"-t",Double.toString(end-start),"-an","-vf","showinfo","-fps_mode","passthrough","-pix_fmt","bgra","-f","rawvideo","-").start();
        BlockingQueue<Long> times=new LinkedBlockingQueue<>();
        Thread clock=new Thread(()->{
            Pattern key=Pattern.compile("pts_time:([-+.e0-9]+)");
            try(BufferedReader log=new BufferedReader(new InputStreamReader(p.getErrorStream()))){
                String s;while((s=log.readLine())!=null){Matcher m=key.matcher(s);if(m.find())times.add(Math.round((start+Double.parseDouble(m.group(1)))*1000));}
            }catch(IOException ex){throw new RuntimeException(ex);}
        });clock.start();
        Vision v=new Vision();int[] argb=new int[720*1600];byte[] data=new byte[argb.length*4];
        IntBuffer ints=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();int n=0;
        try(InputStream in=p.getInputStream();DataOutputStream o=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(output)))){
            while(in.readNBytes(data,0,data.length)==data.length){
                Long t=times.poll(2,TimeUnit.SECONDS);if(t==null)throw new IOException("missing PTS");
                ints.position(0);ints.get(argb);o.writeLong(t);
                Sequence.write(o,v.analyze(argb,720,1600,true));
                for(int y=826;y<1134;y++)o.write(data,4*(y*720+46),48*4);
                n++;
            }
        }
        clock.join();if(p.waitFor()!=0||n==0)throw new IOException("FFmpeg failed");
        System.out.println(output.getName()+" "+n);
    }
    public static void main(String[] args)throws Exception{
        File[] files=new File(args[1]).listFiles(x->x.getName().endsWith(".mp4"));Arrays.sort(files);
        File out=new File(args[3]);out.mkdirs();
        ExecutorService pool=Executors.newFixedThreadPool(3);List<Future<?>> pending=new ArrayList<>();
        int k=0;
        for(String line:Files.readAllLines(Paths.get(args[2]))){
            String[] f=line.trim().split("\\s+");int i=Integer.parseInt(f[0]);double a=Double.parseDouble(f[1]),b=Double.parseDouble(f[2]);
            File output=new File(out,String.format(Locale.ROOT,"%02d_%02d.dat",++k,i));
            if(output.exists()&&output.length()>500000)continue;
            pending.add(pool.submit(()->{window(args[0],files[i],Math.max(0,a-.68),b+4.0,output);return null;}));
        }
        pool.shutdown();for(Future<?> f:pending)f.get();
    }
}
