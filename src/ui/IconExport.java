package ui;

import java.io.File;

import javax.imageio.ImageIO;

/**
 * 把 {@link AppIcon} 的程序化图标导出为 macOS iconset 所需的各尺寸 PNG。
 *
 * <p>打包脚本 {@code package.sh} 用它生成 iconutil 的输入目录，
 * 这样 dock 图标不依赖仓库里的二进制图片素材。
 */
public final class IconExport {

    private IconExport() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("用法: ui.IconExport <iconset目录>");
            System.exit(1);
        }
        File dir = new File(args[0]);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("无法创建目录: " + dir);
        }
        // 名称与尺寸遵循 iconutil 的命名约定
        String[][] specs = {
            {"icon_16x16.png", "16"}, {"icon_16x16@2x.png", "32"},
            {"icon_32x32.png", "32"}, {"icon_32x32@2x.png", "64"},
            {"icon_128x128.png", "128"}, {"icon_128x128@2x.png", "256"},
            {"icon_256x256.png", "256"}, {"icon_256x256@2x.png", "512"},
            {"icon_512x512.png", "512"}, {"icon_512x512@2x.png", "1024"},
        };
        for (String[] s : specs) {
            ImageIO.write(AppIcon.render(Integer.parseInt(s[1])), "png",
                    new File(dir, s[0]));
        }
        System.out.println("已输出 iconset: " + dir);
    }
}
