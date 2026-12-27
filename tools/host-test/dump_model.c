/* أداة اختبار مضيف: DWG -> نموذج MIM2 إلى ملف + إحصاءات (GPL-3.0-or-later).
 * ليست جزءًا من التطبيق؛ تُبنى ضد LibreDWG مضيف كما في README القسم. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
char *mimar_dwg_file_to_model (const char *path, size_t *out_len,
                               char *errbuf, size_t errcap);
int
main (int argc, char **argv)
{
  char err[256] = "";
  size_t len = 0;
  char *model;
  struct timespec a, b;
  FILE *f;
  if (argc != 3)
    {
      fprintf (stderr, "usage: dump_model in.dwg out.mim2\n");
      return 2;
    }
  clock_gettime (CLOCK_MONOTONIC, &a);
  model = mimar_dwg_file_to_model (argv[1], &len, err, sizeof (err));
  clock_gettime (CLOCK_MONOTONIC, &b);
  if (!model)
    {
      printf ("ERROR %s\n", err);
      return 1;
    }
  f = fopen (argv[2], "wb");
  fwrite (model, 1, len, f);
  fclose (f);
  printf ("model_bytes=%zu ms=%.0f warnings=%u mask=0x%x insunits=%d\n",
          len,
          (b.tv_sec - a.tv_sec) * 1000.0 + (b.tv_nsec - a.tv_nsec) / 1e6,
          (unsigned)(unsigned char)model[8]
              | ((unsigned)(unsigned char)model[9] << 8),
          (unsigned)(unsigned char)model[12],
          (int)(unsigned char)model[16]);
  free (model);
  return 0;
}
