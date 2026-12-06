package id.tutur.app.data

import id.tutur.app.data.parser.ParsedBook
import id.tutur.app.data.parser.ParsedChapter

object SampleBookSeeder {
    fun buildSampleBook(): ParsedBook = ParsedBook(
        title = "Lampu Kecil di Ujung Stasiun",
        author = "Contoh Bacaan Tutur",
        format = "TXT",
        chapters = listOf(
            ParsedChapter(
                title = "Bab 1 — Hujan di Peron Tiga",
                contentText = """
                    Hujan sore itu turun perlahan di atas atap seng Stasiun Lempuyangan, menciptakan irama lembut yang membuat siapa saja ingin berhenti sejenak dari tergesa-gesa. Raka duduk di bangku kayu dekat tiang besi tua sambil memegang buku saku bersampul cokelat pudar. Kereta terakhir menuju timur baru akan berangkat dua puluh menit lagi, cukup lama untuk menyelesaikan satu bab yang tertunda sejak pagi.

                    Di seberang rel, sebuah lampu kuning kecil menyala di jendela ruang petugas sinyal. Cahayanya hangat, tidak menyilaukan, justru menenangkan mata setelah seharian menatap layar kerja yang terang. Raka membuka halaman yang ditandai selembar tiket kereta minggu lalu. Ketika matanya mulai letih mengikuti baris demi baris huruf kecil, ia teringat kebiasaan lamanya: membaca pelan dalam hati seolah ada seseorang yang sedang bercerita di sampingnya.

                    Pelan-pelan, suara riuh peron mereda di belakang pikirannya. Setiap kalimat terasa lebih utuh ketika diberi jeda yang wajar, tidak dikejar-kejar, tidak pula dilewati begitu saja. Seorang ibu tua di ujung bangku tersenyum melihat Raka begitu khusyuk, lalu kembali merapikan selendangnya saat angin malam mulai berembus masuk ke peron tiga.
                """.trimIndent(),
            ),
            ParsedChapter(
                title = "Bab 2 — Pulang Membawa Cerita",
                contentText = """
                    Peluit panjang terdengar dari arah barat, disusul sorot lampu lokomotif yang membelah rintik hujan. Penumpang mulai berdiri, mengangkat tas masing-masing, dan berbaris rapi di belakang garis kuning. Raka menyelipkan kembali pembatas bukunya dengan tenang. Ia belum selesai membaca seluruh kisah, tetapi bagian yang baru saja ia resapi sudah cukup menemani sisa perjalanannya malam ini.

                    Di dalam gerbong yang berayun pelan, Raka memilih kursi dekat jendela. Kaca yang berembun memantulkan cahaya kota yang perlahan menjauh, berganti hamparan sawah gelap dan lampu-lampu rumah yang berjarak. Ia membuka kembali bukunya di bab kedua. Kali ini, ritme roda kereta di atas sambungan rel terasa seperti metronom alami yang menjaga konsentrasinya tetap utuh.

                    Membaca di sela perjalanan ternyata tidak harus melelahkan. Ketika mata diberi ruang untuk bernapas dan telinga ikut menyimak alur cerita, halaman demi halaman mengalir tanpa terasa berat. Sebelum kereta tiba di stasiun tujuan, Raka menutup bukunya dengan perasaan hangat—sadar bahwa cerita yang baik selalu menemukan cara paling tenang untuk tinggal di ingatan.
                """.trimIndent(),
            ),
        ),
    )
}
