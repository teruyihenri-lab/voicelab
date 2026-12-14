#include <jni.h>
#include <stdio.h>
#include <stdint.h>
#include <stdlib.h>
#ifdef HOST_TEST
#include "lame_host_abi.h"
#else
#include <lame/lame.h>
#endif

// Input: headerless little-endian 16-bit stereo PCM at the requested sample rate.
JNIEXPORT jint JNICALL Java_com_hanzi_voicelab_core_NativeMp3_encodeNative(JNIEnv *env,jobject self,jstring jraw,jstring jout,jint rate,jint kbps){
    (void)self;
    if((rate!=48000 && rate!=44100) || !(kbps==128||kbps==192||kbps==256||kbps==320))return -10;
    const char *raw=(*env)->GetStringUTFChars(env,jraw,NULL); if(!raw)return -11;
    const char *out=(*env)->GetStringUTFChars(env,jout,NULL); if(!out){(*env)->ReleaseStringUTFChars(env,jraw,raw);return -11;}
    FILE *f=fopen(raw,"rb"),*g=NULL; lame_t enc=NULL; int code=-1;
    if(!f)goto end;
    g=fopen(out,"wb");if(!g){code=-2;goto end;}
    enc=lame_init();if(!enc){code=-3;goto end;}
    if(lame_set_in_samplerate(enc,rate)<0||lame_set_out_samplerate(enc,rate)<0||lame_set_num_channels(enc,2)<0||lame_set_brate(enc,kbps)<0||lame_set_quality(enc,2)<0||lame_set_bWriteVbrTag(enc,0)<0||lame_init_params(enc)<0){code=-4;goto end;}
    unsigned char bytes[4608],mp3[16384];short pcm[2304];size_t n;long long frames=0;
    while((n=fread(bytes,1,sizeof(bytes),f))>0){if(n%4){code=-5;goto end;}for(size_t i=0;i<n/2;i++)pcm[i]=(short)((uint16_t)bytes[2*i]|((uint16_t)bytes[2*i+1]<<8));int got=lame_encode_buffer_interleaved(enc,pcm,(int)(n/4),mp3,(int)sizeof(mp3));if(got<0||(got>0&&fwrite(mp3,1,(size_t)got,g)!=(size_t)got)){code=-6;goto end;}frames+=n/4;}
    if(ferror(f)||frames==0){code=-7;goto end;}
    int got=lame_encode_flush(enc,mp3,(int)sizeof(mp3));if(got<0||(got>0&&fwrite(mp3,1,(size_t)got,g)!=(size_t)got)||fflush(g)!=0){code=-8;goto end;}
    code=0;
end:
    if(enc)lame_close(enc);if(f)fclose(f);if(g&&fclose(g)!=0)code=-9;if(code!=0)remove(out);
    (*env)->ReleaseStringUTFChars(env,jout,out);(*env)->ReleaseStringUTFChars(env,jraw,raw);return code;
}
