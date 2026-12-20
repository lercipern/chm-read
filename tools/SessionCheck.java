/*
 * CHM Reader
 * Author: Yolo Zhang
 * Copyright (c) 2026 Yolo Zhang
 * SPDX-License-Identifier: GPL-3.0-only OR LicenseRef-CHM-Reader-Commercial
 * License: https://www.gnu.org/licenses/gpl-3.0.html
 *
 * This software is dual-licensed under GPL-3.0-only or a commercial license.
 * Commercial use without GPL obligations requires a commercial license.
 * Contact: zylzyl2006@163.com
 *
 * See LICENSE and COMMERCIAL-LICENSE.md in the project root for details.
 */

import com.zyl.chmreader.ChmSession;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

/** Developer smoke test for ChmSession (no JavaFX required). */
public class SessionCheck {
    public static void main(String[] args) throws Exception {
        ChmSession session = new ChmSession(Path.of(args[0]));
        System.out.println("home=" + session.getHomeUrl());
        System.out.println("charset=" + session.getCharsetName());
        System.out.println("entries=" + session.listEntries().size());
        System.out.println("tocChildren=" + session.getTopicsTree().children.size());

        HttpClient client = HttpClient.newHttpClient();
        for (String path : new String[]{"/", "/1.html", "/document.css",
                "/images/montinz_style.css", "/no-such-page.html"}) {
            URI uri = URI.create(session.urlFor(path));
            HttpResponse<byte[]> response = client.send(
                    HttpRequest.newBuilder(uri).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            System.out.println(path + " -> " + response.statusCode() + " "
                    + response.headers().firstValue("Content-Type").orElse("")
                    + " bytes=" + response.body().length);
        }
        session.close();
    }
}
