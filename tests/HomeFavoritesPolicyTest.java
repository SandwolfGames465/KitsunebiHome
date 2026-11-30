package com.android.cts.kitsunebihome;
class HomeFavoritesPolicyTest {
 static int n;static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 public static void main(String[] x){
  int N=HomeFavoritesPolicy.NONE,W=HomeFavoritesPolicy.WRAP,H=HomeFavoritesPolicy.WRAP;
  ok(HomeFavoritesPolicy.widgetArea(false,true,false,0,false)==W);
  ok(HomeFavoritesPolicy.widgetArea(false,true,false,5,true)==W);
  ok(HomeFavoritesPolicy.widgetArea(false,false,false,0,false)==N);
  ok(HomeFavoritesPolicy.widgetArea(false,false,true,0,true)==W);
  ok(HomeFavoritesPolicy.widgetArea(true,true,false,2,true)==H);
  ok(HomeFavoritesPolicy.widgetArea(true,true,false,0,true)==W);
  ok(HomeFavoritesPolicy.widgetArea(true,true,true,0,false)==W);
  ok(HomeFavoritesPolicy.widgetArea(true,false,false,0,true)==W);
  ok(HomeFavoritesPolicy.widgetArea(true,true,false,0,false)==W);
  ok(HomeFavoritesPolicy.widgetArea(true,false,false,0,false)==N);
  ok(HomeFavoritesPolicy.widgetArea(true,false,false,1,false)==H);
  ok(HomeFavoritesPolicy.nearestColumn(0,500,5)==0);ok(HomeFavoritesPolicy.nearestColumn(499,500,5)==4);
  ok(HomeFavoritesPolicy.nearestColumn(250,500,5)==2);ok(HomeFavoritesPolicy.nearestColumn(-9,500,5)==0);ok(HomeFavoritesPolicy.nearestColumn(900,500,5)==4);
  ok(HomeFavoritesPolicy.nearestColumn(1,0,5)==0);
  ok(HomeFavoritesPolicy.lastRowTarget(0,5,2)==-1);
  ok(HomeFavoritesPolicy.lastRowTarget(12,5,1)==11);ok(HomeFavoritesPolicy.lastRowTarget(12,5,0)==10);ok(HomeFavoritesPolicy.lastRowTarget(12,5,4)==11);
  ok(HomeFavoritesPolicy.lastRowTarget(10,5,3)==8);ok(HomeFavoritesPolicy.lastRowTarget(3,5,4)==2);
  ok(FocusPolicy.move(11,12,5,FocusPolicy.DOWN)==FocusPolicy.EXIT_DOWN);
  ok(FocusPolicy.move(2,12,5,FocusPolicy.UP)==FocusPolicy.EXIT_UP);
  ok(FocusPolicy.move(0,12,5,FocusPolicy.LEFT)==FocusPolicy.STAY);
  ok(FocusPolicy.move(2,12,5,FocusPolicy.DOWN)==7);
  ok(HomeFavoritesPolicy.zoneHeight(new int[]{},4)==0);
  ok(HomeFavoritesPolicy.zoneHeight(new int[]{60},4)==60);
  ok(HomeFavoritesPolicy.zoneHeight(new int[]{60,0,0},4)==60);
  ok(HomeFavoritesPolicy.zoneHeight(new int[]{60,220},4)==284);
  ok(HomeFavoritesPolicy.zoneHeight(new int[]{60,220,330},4)==618);
  ok(HomeFavoritesPolicy.zoneHeight(new int[]{60,48,220,330,40},4)==714);
  System.out.println("home favorites policy: "+n+" checks passed");
 }}
