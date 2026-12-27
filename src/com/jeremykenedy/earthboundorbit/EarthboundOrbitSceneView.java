package com.jeremykenedy.earthboundorbit;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.preference.PreferenceManager;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Random;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class EarthboundOrbitSceneView extends GLSurfaceView implements GLSurfaceView.Renderer {
  private static final int LATITUDE_SEGMENTS = 48;
  private static final int LONGITUDE_SEGMENTS = 96;
  private static final int MAX_STARS = 950;
  private static final float EARTH_RADIUS = 1f;
  private static final String EARTH_VERTEX_SHADER =
      "attribute vec3 aPosition;"
          + "attribute vec2 aTexCoord;"
          + "uniform mat4 uMvp;"
          + "uniform mat4 uModel;"
          + "varying vec2 vTexCoord;"
          + "varying vec3 vNormal;"
          + "varying vec3 vPosition;"
          + "void main(){vec4 world=uModel*vec4(aPosition,1.0);"
          + "vPosition=world.xyz;vNormal=mat3(uModel)*aPosition;"
          + "vTexCoord=aTexCoord;gl_Position=uMvp*vec4(aPosition,1.0);} ";
  private static final String EARTH_FRAGMENT_SHADER =
      "precision mediump float;"
          + "uniform sampler2D uTexture;uniform vec3 uLight;uniform vec3 uCamera;"
          + "uniform float uAtmosphere;uniform float uExposure;"
          + "varying vec2 vTexCoord;varying vec3 vNormal;varying vec3 vPosition;"
          + "void main(){vec3 n=normalize(vNormal);vec3 v=normalize(uCamera-vPosition);"
          + "vec3 l=normalize(uLight);float nl=dot(n,l);"
          + "vec3 tex=texture2D(uTexture,vTexCoord).rgb;"
          + "vec3 base=pow(tex,vec3(2.2));"
          + "float light=smoothstep(-.065,.09,nl);"
          + "float ocean=smoothstep(.04,.18,tex.b-max(tex.r,tex.g));"
          + "float highlight=pow(max(dot(n,normalize(l+v)),0.),86.0)*ocean;"
          + "vec3 color=base*(.012+max(nl,0.)*1.32)*light+base*.008;"
          + "color+=vec3(.86,.9,1.)*highlight*.5*light;"
          + "float rim=pow(1.-max(dot(n,v),0.),3.3);"
          + "color+=mix(vec3(.015,.09,.34),vec3(.28,.38,.49),light)"
          + "*rim*uAtmosphere*smoothstep(-.3,.5,nl);"
          + "color=vec3(1.)-exp(-color*uExposure);"
          + "gl_FragColor=vec4(pow(max(color,vec3(0.)),vec3(.454545)),1.);} ";
  private static final String CLOUD_FRAGMENT_SHADER =
      "precision mediump float;uniform sampler2D uTexture;uniform vec3 uLight;"
          + "uniform vec3 uCamera;uniform float uClouds;uniform float uCloudTime;"
          + "varying vec2 vTexCoord;varying vec3 vNormal;varying vec3 vPosition;"
          + "void main(){vec2 uv=vec2(fract(vTexCoord.x+uCloudTime),vTexCoord.y);"
          + "vec3 map=texture2D(uTexture,uv).rgb;"
          + "float white=min(map.r,min(map.g,map.b));"
          + "float mask=smoothstep(.46,.86,white)*(1.-smoothstep(.88,1.,abs(vTexCoord.y*2.-1.)));"
          + "float sun=max(dot(normalize(vNormal),normalize(uLight)),0.);"
          + "vec3 light=mix(vec3(.04,.1,.2),vec3(.93,.97,1.),sqrt(sun));"
          + "gl_FragColor=vec4(light,mask*uClouds);}";
  private static final String ATMOSPHERE_FRAGMENT_SHADER =
      "precision mediump float;uniform float uStrength;uniform vec3 uCamera;uniform vec3"
          + " uLight;varying vec3 vNormal;varying vec3 vPosition;void main(){vec3"
          + " n=normalize(vNormal);vec3 v=normalize(uCamera-vPosition);float"
          + " rim=pow(1.0-max(dot(n,v),0.0),3.2);float"
          + " sun=smoothstep(-.3,.65,dot(n,normalize(uLight)));gl_FragColor=vec4(mix(vec3(.12,.32,.8),vec3(.22,.56,1.),sun),rim*uStrength*sun*.6);}"
          + " ";
  private static final String ATMOSPHERE_VERTEX_SHADER =
      "attribute vec3 aPosition;uniform mat4 uMvp;uniform mat4 uModel;"
          + "varying vec3 vNormal;varying vec3 vPosition;"
          + "void main(){vec4 world=uModel*vec4(aPosition,1.0);"
          + "vPosition=world.xyz;vNormal=mat3(uModel)*aPosition;"
          + "gl_Position=uMvp*vec4(aPosition,1.0);} ";
  private static final String STAR_VERTEX_SHADER =
      "attribute vec3 aPosition;attribute float aSize;attribute float aAlpha;"
          + "uniform mat4 uMvp;varying float vAlpha;"
          + "void main(){gl_Position=uMvp*vec4(aPosition,1.0);"
          + "gl_PointSize=aSize;vAlpha=aAlpha;} ";
  private static final String STAR_FRAGMENT_SHADER =
      "precision mediump float;varying float vAlpha;"
          + "void main(){float r=length(gl_PointCoord-vec2(0.5));"
          + "float edge=1.0-smoothstep(0.28,0.5,r);"
          + "gl_FragColor=vec4(vec3(0.68,0.80,1.0),edge*vAlpha);} ";

  private final OrbitOptions options;
  private final float cloudAmount, cloudSpeed, exposure, distance;
  private final float[] sun = new float[3];
  private final int frameInterval;
  private final android.os.Handler frames =
      new android.os.Handler(android.os.Looper.getMainLooper());
  private final Runnable tick =
      new Runnable() {
        @Override
        public void run() {
          if (!running) return;
          requestRender();
          frames.postDelayed(this, frameInterval);
        }
      };
  private int cloudProgram;

  private final FloatBuffer sphereVertices;
  private final FloatBuffer starVertices;
  private final ShortBuffer sphereIndices;
  private final int indexCount;
  private final float[] projection = new float[16];
  private final float[] view = new float[16];
  private final float[] camera = new float[16];
  private final float[] model = new float[16];
  private final float[] atmosphereModel = new float[16];
  private final float[] cameraPosition = new float[3];
  private final float[] mvp = new float[16];
  private final float[] starModel = new float[16];
  private final float[] starMvp = new float[16];
  private final long startedAt = System.nanoTime();
  private int earthProgram;
  private int atmosphereProgram;
  private int starProgram;
  private int earthPosition;
  private int earthTexCoord;
  private int earthMvp;
  private int earthModelUniform;
  private int earthLight;
  private int earthAtmosphere;
  private int earthSampler;
  private int atmospherePosition;
  private int atmosphereMvp;
  private int atmosphereModelUniform;
  private int atmosphereStrength;
  private int starPosition;
  private int starSize;
  private int starAlpha;
  private int starMvpLocation;
  private int earthTexture;
  private int width;
  private int height;
  private volatile boolean running;

  EarthboundOrbitSceneView(Context context) {
    super(context);
    SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
    options =
        OrbitOptions.resolve(
            preferences.getString("stars", "balanced"),
            preferences.getString("spin", "natural"),
            preferences.getString("atmosphere", "subtle"),
            preferences.getString("camera", "orbit"),
            preferences.getBoolean("randomize_all", false),
            new Random(System.currentTimeMillis()));
    Random appearanceRandom = new Random();
    boolean randomize = preferences.getBoolean("randomize_all", false);
    int[] appearance = new int[SettingsValues.APPEARANCE.length];
    for (int i = 0; i < appearance.length; i++) {
      String[] row = SettingsValues.APPEARANCE[i];
      appearance[i] =
          SettingsValues.appearance(
              row[0], preferences.getString(row[0], row[2]), randomize, appearanceRandom);
    }
    cloudAmount = new float[] {0f, .25f, .55f, .92f}[appearance[0]];
    cloudSpeed = new float[] {.0002f, .00065f, .0016f}[appearance[1]];
    float[][] lights = {{-.65f, .28f, .72f}, {-.93f, .16f, .12f}, {-.94f, .08f, -.38f}};
    System.arraycopy(lights[appearance[2]], 0, sun, 0, 3);
    distance = new float[] {1.28f, 1f, .81f}[appearance[3]];
    exposure = new float[] {.8f, 1.18f, 1.65f}[appearance[4]];
    frameInterval = new int[] {66, 33, 16}[appearance[5]];
    sphereVertices =
        directFloatBuffer(
            OrbitalGeometry.createSphereVertices(LATITUDE_SEGMENTS, LONGITUDE_SEGMENTS));
    short[] indices = OrbitalGeometry.createSphereIndices(LATITUDE_SEGMENTS, LONGITUDE_SEGMENTS);
    sphereIndices = directShortBuffer(indices);
    indexCount = indices.length;
    float[] stars = new float[options.starCount * 5];
    OrbitalGeometry.fillStars(stars, options.starCount, 20261008L);
    starVertices = directFloatBuffer(stars);
    setEGLContextClientVersion(2);
    setPreserveEGLContextOnPause(true);
    setRenderer(this);
    setRenderMode(RENDERMODE_WHEN_DIRTY);
  }

  void start() {
    if (running) return;
    running = true;
    frames.post(tick);
  }

  void stop() {
    running = false;
    frames.removeCallbacks(tick);
  }

  @Override
  public void onSurfaceCreated(GL10 unused, EGLConfig config) {
    GLES20.glClearColor(0.005f, 0.009f, 0.025f, 1f);
    GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    GLES20.glDepthFunc(GLES20.GL_LEQUAL);
    GLES20.glEnable(GLES20.GL_CULL_FACE);
    earthProgram = createProgram(EARTH_VERTEX_SHADER, EARTH_FRAGMENT_SHADER);
    atmosphereProgram = createProgram(ATMOSPHERE_VERTEX_SHADER, ATMOSPHERE_FRAGMENT_SHADER);
    starProgram = createProgram(STAR_VERTEX_SHADER, STAR_FRAGMENT_SHADER);
    cloudProgram = createProgram(EARTH_VERTEX_SHADER, CLOUD_FRAGMENT_SHADER);
    cacheLocations();
    earthTexture = loadEarthTexture();
  }

  @Override
  public void onSurfaceChanged(GL10 unused, int width, int height) {
    this.width = width;
    this.height = height;
    GLES20.glViewport(0, 0, width, height);
    Matrix.perspectiveM(projection, 0, 38f, (float) width / Math.max(1, height), 0.1f, 40f);
  }

  @Override
  public void onDrawFrame(GL10 unused) {
    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
    if (!running || width == 0 || height == 0) return;
    float time = (System.nanoTime() - startedAt) / 1_000_000_000f;
    drawStars(time);
    drawEarth(time);
    if (cloudAmount > 0f) drawClouds(time);
    if (options.atmosphereStrength > 0f) drawAtmosphere();
  }

  private void drawStars(float time) {
    Matrix.setIdentityM(starModel, 0);
    Matrix.rotateM(starModel, 0, time * 0.05f, 0.1f, 1f, 0.2f);
    Matrix.multiplyMM(view, 0, projection, 0, cameraView(time), 0);
    Matrix.multiplyMM(starMvp, 0, view, 0, starModel, 0);
    GLES20.glUseProgram(starProgram);
    GLES20.glUniformMatrix4fv(starMvpLocation, 1, false, starMvp, 0);
    GLES20.glEnable(GLES20.GL_BLEND);
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE);
    GLES20.glDepthMask(false);
    starVertices.position(0);
    GLES20.glEnableVertexAttribArray(starPosition);
    GLES20.glVertexAttribPointer(starPosition, 3, GLES20.GL_FLOAT, false, 20, starVertices);
    starVertices.position(3);
    GLES20.glEnableVertexAttribArray(starSize);
    GLES20.glVertexAttribPointer(starSize, 1, GLES20.GL_FLOAT, false, 20, starVertices);
    starVertices.position(4);
    GLES20.glEnableVertexAttribArray(starAlpha);
    GLES20.glVertexAttribPointer(starAlpha, 1, GLES20.GL_FLOAT, false, 20, starVertices);
    GLES20.glDrawArrays(GLES20.GL_POINTS, 0, options.starCount);
    GLES20.glDisableVertexAttribArray(starPosition);
    GLES20.glDisableVertexAttribArray(starSize);
    GLES20.glDisableVertexAttribArray(starAlpha);
    GLES20.glDepthMask(true);
    GLES20.glDisable(GLES20.GL_BLEND);
  }

  private void drawEarth(float time) {
    Matrix.setIdentityM(model, 0);
    Matrix.rotateM(model, 0, 23.4f, 0f, 0f, 1f);
    Matrix.rotateM(model, 0, time * options.spinDegreesPerSecond, 0f, 1f, 0f);
    Matrix.multiplyMM(view, 0, projection, 0, cameraView(time), 0);
    Matrix.multiplyMM(mvp, 0, view, 0, model, 0);
    GLES20.glUseProgram(earthProgram);
    GLES20.glUniformMatrix4fv(earthMvp, 1, false, mvp, 0);
    GLES20.glUniformMatrix4fv(earthModelUniform, 1, false, model, 0);
    GLES20.glUniform3f(earthLight, sun[0], sun[1], sun[2]);
    GLES20.glUniform1f(earthAtmosphere, options.atmosphereStrength);
    GLES20.glUniform3fv(GLES20.glGetUniformLocation(earthProgram, "uCamera"), 1, cameraPosition, 0);
    GLES20.glUniform1f(GLES20.glGetUniformLocation(earthProgram, "uExposure"), exposure);
    GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, earthTexture);
    GLES20.glUniform1i(earthSampler, 0);
    drawMesh(earthProgram);
  }

  private void drawClouds(float time) {
    System.arraycopy(model, 0, atmosphereModel, 0, 16);
    Matrix.scaleM(atmosphereModel, 0, 1.007f, 1.007f, 1.007f);
    Matrix.multiplyMM(mvp, 0, view, 0, atmosphereModel, 0);
    GLES20.glUseProgram(cloudProgram);
    GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(cloudProgram, "uMvp"), 1, false, mvp, 0);
    GLES20.glUniformMatrix4fv(
        GLES20.glGetUniformLocation(cloudProgram, "uModel"), 1, false, atmosphereModel, 0);
    GLES20.glUniform3fv(GLES20.glGetUniformLocation(cloudProgram, "uCamera"), 1, cameraPosition, 0);
    GLES20.glUniform3fv(GLES20.glGetUniformLocation(cloudProgram, "uLight"), 1, sun, 0);
    GLES20.glUniform1f(GLES20.glGetUniformLocation(cloudProgram, "uClouds"), cloudAmount);
    GLES20.glUniform1f(GLES20.glGetUniformLocation(cloudProgram, "uCloudTime"), time * cloudSpeed);
    GLES20.glUniform1i(GLES20.glGetUniformLocation(cloudProgram, "uTexture"), 0);
    GLES20.glEnable(GLES20.GL_BLEND);
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    GLES20.glDepthMask(false);
    drawMesh(cloudProgram);
    GLES20.glDepthMask(true);
    GLES20.glDisable(GLES20.GL_BLEND);
  }

  private void drawAtmosphere() {
    System.arraycopy(model, 0, atmosphereModel, 0, 16);
    Matrix.scaleM(atmosphereModel, 0, 1.025f, 1.025f, 1.025f);
    Matrix.multiplyMM(mvp, 0, view, 0, atmosphereModel, 0);
    GLES20.glUseProgram(atmosphereProgram);
    GLES20.glUniformMatrix4fv(atmosphereMvp, 1, false, mvp, 0);
    GLES20.glUniformMatrix4fv(atmosphereModelUniform, 1, false, atmosphereModel, 0);
    GLES20.glUniform1f(atmosphereStrength, options.atmosphereStrength);
    GLES20.glUniform3fv(
        GLES20.glGetUniformLocation(atmosphereProgram, "uCamera"), 1, cameraPosition, 0);
    GLES20.glUniform3fv(GLES20.glGetUniformLocation(atmosphereProgram, "uLight"), 1, sun, 0);
    GLES20.glEnable(GLES20.GL_BLEND);
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE);
    GLES20.glDepthMask(false);
    drawMesh(atmosphereProgram);
    GLES20.glDepthMask(true);
    GLES20.glDisable(GLES20.GL_BLEND);
  }

  private float[] cameraView(float time) {
    float phase = time * options.cameraOrbitSpeed;
    OrbitalGeometry.fillCameraPosition(phase, cameraPosition);
    cameraPosition[2] *= distance;
    Matrix.setLookAtM(
        camera, 0, cameraPosition[0], cameraPosition[1], cameraPosition[2], 0f, 0f, 0f, 0f, 1f, 0f);
    return camera;
  }

  private void drawMesh(int program) {
    sphereVertices.position(0);
    int position = GLES20.glGetAttribLocation(program, "aPosition");
    GLES20.glEnableVertexAttribArray(position);
    GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 20, sphereVertices);
    sphereVertices.position(3);
    int texCoord = GLES20.glGetAttribLocation(program, "aTexCoord");
    if (texCoord >= 0) {
      GLES20.glEnableVertexAttribArray(texCoord);
      GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 20, sphereVertices);
    }
    sphereIndices.position(0);
    GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, sphereIndices);
    GLES20.glDisableVertexAttribArray(position);
    if (texCoord >= 0) GLES20.glDisableVertexAttribArray(texCoord);
  }

  private int loadEarthTexture() {
    BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
    decodeOptions.inScaled = false;
    Bitmap bitmap = BitmapFactory.decodeResource(getResources(), R.raw.earth_clouds, decodeOptions);
    if (bitmap == null) throw new IllegalStateException("Earth texture could not be decoded");
    int[] textures = new int[1];
    GLES20.glGenTextures(1, textures, 0);
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0]);
    GLES20.glTexParameteri(
        GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
    GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
    bitmap.recycle();
    return textures[0];
  }

  private static FloatBuffer directFloatBuffer(float[] values) {
    FloatBuffer buffer =
        ByteBuffer.allocateDirect(values.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    buffer.put(values).position(0);
    return buffer;
  }

  private static ShortBuffer directShortBuffer(short[] values) {
    ShortBuffer buffer =
        ByteBuffer.allocateDirect(values.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
    buffer.put(values).position(0);
    return buffer;
  }

  private static int createProgram(String vertexSource, String fragmentSource) {
    int vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource);
    int fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
    int program = GLES20.glCreateProgram();
    GLES20.glAttachShader(program, vertex);
    GLES20.glAttachShader(program, fragment);
    GLES20.glLinkProgram(program);
    int[] status = new int[1];
    GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
    GLES20.glDeleteShader(vertex);
    GLES20.glDeleteShader(fragment);
    if (status[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
    return program;
  }

  private static int compileShader(int type, String source) {
    int shader = GLES20.glCreateShader(type);
    GLES20.glShaderSource(shader, source);
    GLES20.glCompileShader(shader);
    int[] status = new int[1];
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
    if (status[0] == 0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(shader));
    return shader;
  }

  private void cacheLocations() {
    earthPosition = GLES20.glGetAttribLocation(earthProgram, "aPosition");
    earthTexCoord = GLES20.glGetAttribLocation(earthProgram, "aTexCoord");
    earthMvp = GLES20.glGetUniformLocation(earthProgram, "uMvp");
    earthModelUniform = GLES20.glGetUniformLocation(earthProgram, "uModel");
    earthLight = GLES20.glGetUniformLocation(earthProgram, "uLight");
    earthAtmosphere = GLES20.glGetUniformLocation(earthProgram, "uAtmosphere");
    earthSampler = GLES20.glGetUniformLocation(earthProgram, "uTexture");
    atmospherePosition = GLES20.glGetAttribLocation(atmosphereProgram, "aPosition");
    atmosphereMvp = GLES20.glGetUniformLocation(atmosphereProgram, "uMvp");
    atmosphereModelUniform = GLES20.glGetUniformLocation(atmosphereProgram, "uModel");
    atmosphereStrength = GLES20.glGetUniformLocation(atmosphereProgram, "uStrength");
    starPosition = GLES20.glGetAttribLocation(starProgram, "aPosition");
    starSize = GLES20.glGetAttribLocation(starProgram, "aSize");
    starAlpha = GLES20.glGetAttribLocation(starProgram, "aAlpha");
    starMvpLocation = GLES20.glGetUniformLocation(starProgram, "uMvp");
  }
}
