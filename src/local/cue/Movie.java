package local.cue;

import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.Surface;
import java.io.*;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.*;

/** Pending gallery item is published only after MP4 finalization. No audio track. */
final class Movie {
    static final String PREFS="clips";
    private final Context app;
    private final ContentResolver resolver;
    private final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    private final VideoSurface gl=new VideoSurface();
    private MediaCodec codec;
    private MediaMuxer mux;
    private Surface input;
    private Uri uri;
    private ParcelFileDescriptor fd;
    private int track=-1,count;
    private long firstNs,firstOut=-1,lastUs=-1,lastSpace;
    private String name;
    int frameRate=30;
    Movie(Context ctx){app=ctx;resolver=app.getContentResolver();}
    private void space()throws IOException{
        lastSpace=SystemClock.elapsedRealtime();
        if(new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath()).getAvailableBytes()<200L*1024*1024)
            throw new IOException("可用空间不足 200 MB");
    }
    void start(CapturePlan plan,long nowNs)throws IOException{
        space();
        name="CueGuide_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.ROOT).format(new Date())
            +(plan.mode==CapturePlan.TABLE?"_table":"_full")+".mp4";
        MediaFormat format=MediaFormat.createVideoFormat("video/avc",plan.w,plan.h);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        format.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
        codec=MediaCodec.createEncoderByType("video/avc");
        try{
            MediaCodecInfo.VideoCapabilities caps=codec.getCodecInfo().getCapabilitiesForType("video/avc").getVideoCapabilities();
            if(caps.areSizeAndRateSupported(plan.w,plan.h,60))frameRate=60;
        }catch(RuntimeException ignored){frameRate=30;}
        try{
            setupEncoder(format,plan);
        }catch(RuntimeException failed){
            if(frameRate!=60)throw failed;
            if(input!=null){input.release();input=null;}
            codec.release();codec=MediaCodec.createEncoderByType("video/avc");
            frameRate=30;setupEncoder(format,plan);
        }
        gl.init(input,plan.w,plan.h);
        ContentValues cv=new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/CueGuide");
        cv.put(MediaStore.MediaColumns.MIME_TYPE,"video/mp4");
        cv.put(MediaStore.MediaColumns.IS_PENDING,1);
        uri=resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),cv);
        if(uri==null)throw new IOException("无法创建视频");
        fd=resolver.openFileDescriptor(uri,"rw");
        if(fd==null)throw new IOException("无法写入视频");
        mux=new MediaMuxer(fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        firstNs=nowNs;
    }
    private void setupEncoder(MediaFormat format,CapturePlan plan){
        format.setInteger(MediaFormat.KEY_FRAME_RATE,frameRate);
        int base=plan.mode==CapturePlan.TABLE?1900000:3200000;
        format.setInteger(MediaFormat.KEY_BIT_RATE,frameRate==60?base*3/2:base);
        codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
        input=codec.createInputSurface();codec.start();
    }
    void write(ByteBuffer data,long ns)throws IOException{
        if(SystemClock.elapsedRealtime()-lastSpace>=6000)space();
        drain(false);
        gl.draw(data,Math.max(0,ns-firstNs)+1000000L);
        drain(false);
    }
    private void drain(boolean finish)throws IOException{
        long end=SystemClock.elapsedRealtime()+2200;
        for(;;){
            int index=codec.dequeueOutputBuffer(info,finish?15000:0);
            if(index==MediaCodec.INFO_TRY_AGAIN_LATER){
                if(!finish)return;
                if(SystemClock.elapsedRealtime()>end)throw new IOException("编码结束超时");
                continue;
            }
            if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                if(track>=0)throw new IOException("编码格式发生变化");
                track=mux.addTrack(codec.getOutputFormat());mux.start();continue;
            }
            if(index<0)continue;
            boolean done=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
            try{
                if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                    ByteBuffer out=codec.getOutputBuffer(index);
                    if(out==null||track<0)throw new IOException("编码器未提供视频数据");
                    if(firstOut<0)firstOut=info.presentationTimeUs;
                    info.presentationTimeUs=Math.max(lastUs+1,info.presentationTimeUs-firstOut);
                    lastUs=info.presentationTimeUs;
                    out.position(info.offset);out.limit(info.offset+info.size);
                    mux.writeSampleData(track,out,info);count++;
                }
            }finally{codec.releaseOutputBuffer(index,false);}
            if(done)return;
        }
    }
    boolean finish()throws IOException{
        try{
            codec.signalEndOfInputStream();drain(true);
            if(count<2)return false;
            mux.stop();mux.release();mux=null;
            fd.close();fd=null;
            ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.IS_PENDING,0);
            if(resolver.update(uri,cv,null,null)!=1)throw new IOException("无法完成相册保存");
            Uri saved=uri;uri=null;
            app.getSharedPreferences(PREFS,0).edit().putString("uri",saved.toString()).putString("name",name).apply();
            return true;
        }finally{release();}
    }
    void release(){
        try{gl.close();}catch(Exception ignored){}
        try{if(input!=null)input.release();}catch(Exception ignored){}
        try{if(codec!=null)codec.release();}catch(Exception ignored){}
        try{if(mux!=null)mux.release();}catch(Exception ignored){}
        try{if(fd!=null)fd.close();}catch(Exception ignored){}
        try{if(uri!=null)resolver.delete(uri,null,null);}catch(Exception ignored){}
        input=null;codec=null;mux=null;fd=null;uri=null;
    }
}
