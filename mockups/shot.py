import sys,asyncio
from playwright.async_api import async_playwright
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch()
        pg=await b.new_page(viewport={'width':1900,'height':900},device_scale_factor=1.5)
        for f in sys.argv[1:]:
            await pg.goto('file:///workspace/work/ebb-app/mockups/'+f+'.html')
            await pg.wait_for_timeout(500)
            await (await pg.query_selector('.frame')).screenshot(path=f+'.png')
        await b.close()
asyncio.run(main())
