package local.cue;

import android.opengl.EGL14;
import android.opengl.EGLExt;
import android.opengl.EGLDisplay;
import android.opengl.EGLContext;
import android.opengl.EGLSurface;
import android.opengl.EGLConfig;
import android.view.Surface;
import java.nio.*;
import static android.opengl.GLES20.*;

/** Upload one BGRA image to the encoder. All calls run on the encoder thread. */
final class VideoSurface {
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLSurface surface=EGL14.EGL_NO_SURFACE;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private int w,h;
    private FloatBuffer vertices;
    private static void check(boolean ok){
        if(!ok)throw new IllegalStateException("EGL / texture");
    }
    private static int shader(int type,String source){
        int id=glCreateShader(type);glShaderSource(id,source);glCompileShader(id);
        int[] result=new int[1];glGetShaderiv(id,GL_COMPILE_STATUS,result,0);check(result[0]!=0);return id;
    }
    void init(Surface input,int width,int height){
        w=width;h=height;
        display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        check(display!=EGL14.EGL_NO_DISPLAY);
        int[] versions=new int[2];
        check(EGL14.eglInitialize(display,versions,0,versions,1));
        int[] cfg={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,
            EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
            0x3142,1,EGL14.EGL_NONE}; // EGL_RECORDABLE_ANDROID
        EGLConfig[] conf=new EGLConfig[1];int[] status=new int[1];
        check(EGL14.eglChooseConfig(display,cfg,0,conf,0,1,status,0)&&status[0]>0);
        context=EGL14.eglCreateContext(display,conf[0],EGL14.EGL_NO_CONTEXT,
            new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
        check(context!=EGL14.EGL_NO_CONTEXT);
        surface=EGL14.eglCreateWindowSurface(display,conf[0],input,new int[]{EGL14.EGL_NONE},0);
        check(surface!=EGL14.EGL_NO_SURFACE);
        check(EGL14.eglMakeCurrent(display,surface,surface,context));
        int v=shader(GL_VERTEX_SHADER,"attribute vec2 xy; varying highp vec2 uv; void main(){gl_Position=vec4(xy,0.,1.); uv=vec2(.5+.5*xy.x,.5-.5*xy.y);}");
        int f=shader(GL_FRAGMENT_SHADER,"precision highp float; varying highp vec2 uv; uniform sampler2D src; void main(){gl_FragColor=vec4(texture2D(src,uv).bgr,1.);}");
        int program=glCreateProgram();glAttachShader(program,v);glAttachShader(program,f);
        glBindAttribLocation(program,0,"xy");glLinkProgram(program);glGetProgramiv(program,GL_LINK_STATUS,status,0);
        check(status[0]!=0);glUseProgram(program);glDeleteShader(v);glDeleteShader(f);
        int[] texture=new int[1];glGenTextures(1,texture,0);glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D,texture[0]);glUniform1i(glGetUniformLocation(program,"src"),0);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
        vertices=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertices.put(new float[]{-1,-1,1,-1,-1,1,1,1});vertices.position(0);
        glEnableVertexAttribArray(0);glVertexAttribPointer(0,2,GL_FLOAT,false,0,vertices);
        glViewport(0,0,w,h);check(glGetError()==GL_NO_ERROR);
    }
    void draw(ByteBuffer data,long nanos){
        data.rewind();
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,data);
        glDrawArrays(GL_TRIANGLE_STRIP,0,4);
        check(glGetError()==GL_NO_ERROR);
        check(EGLExt.eglPresentationTimeANDROID(display,surface,nanos));
        check(EGL14.eglSwapBuffers(display,surface));
    }
    void close(){
        if(display==EGL14.EGL_NO_DISPLAY)return;
        EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
        if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);
        if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);
        EGL14.eglReleaseThread();EGL14.eglTerminate(display);display=EGL14.EGL_NO_DISPLAY;
    }
}
