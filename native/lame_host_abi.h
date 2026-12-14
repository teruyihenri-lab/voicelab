/* Minimal ABI declarations for the locally installed Linux LAME 3.x shared library.
 * Android builds use the actual upstream lame/lame.h, never this test header. */
typedef struct lame_global_struct *lame_t;
lame_t lame_init(void);
int lame_set_in_samplerate(lame_t,int);
int lame_set_out_samplerate(lame_t,int);
int lame_set_num_channels(lame_t,int);
int lame_set_brate(lame_t,int);
int lame_set_quality(lame_t,int);
int lame_set_bWriteVbrTag(lame_t,int);
int lame_init_params(lame_t);
int lame_encode_buffer_interleaved(lame_t,short int[],int,unsigned char*,int);
int lame_encode_flush(lame_t,unsigned char*,int);
int lame_close(lame_t);
